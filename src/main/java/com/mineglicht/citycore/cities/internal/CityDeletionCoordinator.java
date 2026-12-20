package com.mineglicht.citycore.cities.internal;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;
import java.util.logging.Logger;

import com.mineglicht.citycore.cities.api.City;
import com.mineglicht.citycore.core.deletion.CityDataParticipant;
import com.mineglicht.citycore.core.deletion.CityDataRegistry;

/**
 * Elimina una ciudad coordinando a todos los módulos (especificación, "Eliminación"):
 *
 * 1. Marca la ciudad "en eliminación" (se guarda, sobrevive a un reinicio).
 * 2. Llama a deleteCityData de cada participante, en orden de registro.
 * 3. Cuando todos terminan, llama a verify de cada uno.
 * 4. Si todos verifican, borra la ciudad. Si alguno falla, no verifica o no
 *    responde a tiempo, la ciudad queda como "eliminación incompleta" y se
 *    puede reintentar.
 *
 * Se llama desde el hilo principal y el resultado vuelve al hilo principal.
 */
public class CityDeletionCoordinator {

    /** Resultado: completed = true si la ciudad se borró; si no, qué módulos fallaron. */
    public record Report(String cityName, boolean completed, List<Failure> failures) {
    }

    /** Por qué falló un módulo al eliminar. */
    public enum Reason {
        /** Su borrado o su verificación dio error (detail = el mensaje del error). */
        FAILED,
        /** No respondió en cities.deletion-timeout segundos. */
        TIMEOUT,
        /** Borró sin error, pero al verificar aún le quedaban datos. */
        NOT_VERIFIED
    }

    /** Fallo de un módulo: datos, no texto, para que el comando use messages.yml. */
    public record Failure(String participant, Reason reason, String detail) {

        /** Texto para la consola y la auditoría. */
        public String describe() {
            return participant + ": " + switch (reason) {
                case FAILED -> "falló (" + detail + ")";
                case TIMEOUT -> "no respondió a tiempo";
                case NOT_VERIFIED -> "aún quedan datos (no verificó)";
            };
        }
    }

    private final CityServiceImpl cities;
    private final CityDataRegistry registry;
    private final Executor mainThread;
    private final Supplier<Duration> timeout;
    private final Logger logger;

    /** Ciudades con una eliminación en marcha ahora mismo. */
    private final Set<UUID> running = new HashSet<>();

    /**
     * @param mainThread ejecuta en el hilo principal (los participantes pueden terminar en otros hilos)
     * @param timeout    espera máxima por participante y fase (cities.deletion-timeout)
     */
    public CityDeletionCoordinator(CityServiceImpl cities, CityDataRegistry registry, Executor mainThread,
                                   Supplier<Duration> timeout, Logger logger) {
        this.cities = cities;
        this.registry = registry;
        this.mainThread = mainThread;
        this.timeout = timeout;
        this.logger = logger;
    }

    /** true si la ciudad se está eliminando ahora mismo (no solo marcada). */
    public boolean isRunning(UUID cityId) {
        return running.contains(cityId);
    }

    /** Inicia (o reintenta) la eliminación. Lanza CityException si no se puede empezar. */
    public CompletableFuture<Report> delete(UUID cityId) {
        City city = cities.getCity(cityId).orElseThrow(() -> new CityException("city.not-found"));
        if (running.contains(cityId)) {
            throw new CityException("delete.already-running", "city", city.name());
        }
        Duration limit = timeout.get(); // antes de marcar nada: si falla, la ciudad queda intacta
        running.add(cityId);
        cities.setPendingDeletion(cityId, true);
        List<CityDataParticipant> participants = registry.participants();
        logger.info("Eliminando la ciudad " + city.name() + " (" + participants.size() + " módulos con datos).");

        // Fase 1: borrar.
        Map<CityDataParticipant, CompletableFuture<?>> deletes = new LinkedHashMap<>();
        for (CityDataParticipant participant : participants) {
            deletes.put(participant, guard(() -> participant.deleteCityData(cityId), limit));
        }

        return settled(deletes.values()).thenComposeAsync(ignored -> {
            List<Failure> failures = new ArrayList<>();
            // Fase 2: verificar (solo los que borraron sin error).
            Map<CityDataParticipant, CompletableFuture<Boolean>> verifies = new LinkedHashMap<>();
            deletes.forEach((participant, future) -> {
                Throwable error = errorOf(future);
                if (error != null) {
                    failures.add(failureOf(participant, error));
                } else {
                    verifies.put(participant, guard(() -> participant.verify(cityId), limit));
                }
            });
            return settled(verifies.values()).thenApplyAsync(ignored2 -> {
                verifies.forEach((participant, future) -> {
                    Throwable error = errorOf(future);
                    if (error != null) {
                        failures.add(failureOf(participant, error));
                    } else if (!Boolean.TRUE.equals(future.join())) {
                        failures.add(new Failure(participant.getName(), Reason.NOT_VERIFIED, ""));
                    }
                });
                return finish(city, failures);
            }, mainThread);
        }, mainThread).whenComplete((report, error) -> running.remove(cityId));
    }

    private Report finish(City city, List<Failure> failures) {
        if (failures.isEmpty()) {
            cities.removeCity(city.id());
            logger.info("Ciudad " + city.name() + " eliminada por completo.");
            return new Report(city.name(), true, List.of());
        }
        logger.warning("Eliminación incompleta de " + city.name() + ": "
                + String.join("; ", failures.stream().map(Failure::describe).toList()));
        return new Report(city.name(), false, List.copyOf(failures));
    }

    /**
     * Llama al participante sin que un error suyo rompa la coordinación, y con
     * tiempo límite. Se usa copy() para que el límite no afecte al future del participante.
     */
    private static <T> CompletableFuture<T> guard(Supplier<CompletableFuture<T>> call, Duration limit) {
        try {
            CompletableFuture<T> future = call.get();
            if (future == null) {
                return CompletableFuture.failedFuture(new IllegalStateException("devolvió null"));
            }
            return future.copy().orTimeout(limit.toMillis(), TimeUnit.MILLISECONDS);
        } catch (RuntimeException e) {
            return CompletableFuture.failedFuture(e);
        }
    }

    /** Termina cuando todos han terminado, bien o mal (allOf solo esperaría hasta el primer error). */
    private static CompletableFuture<Void> settled(Iterable<? extends CompletableFuture<?>> futures) {
        List<CompletableFuture<?>> handled = new ArrayList<>();
        futures.forEach(f -> handled.add(f.handle((result, error) -> null)));
        return CompletableFuture.allOf(handled.toArray(CompletableFuture[]::new));
    }

    private static Throwable errorOf(CompletableFuture<?> future) {
        try {
            future.join();
            return null;
        } catch (CompletionException e) {
            return e.getCause() == null ? e : e.getCause();
        } catch (RuntimeException e) {
            return e;
        }
    }

    private static Failure failureOf(CityDataParticipant participant, Throwable error) {
        if (error instanceof TimeoutException) {
            return new Failure(participant.getName(), Reason.TIMEOUT, "");
        }
        return new Failure(participant.getName(), Reason.FAILED, String.valueOf(error.getMessage()));
    }
}
