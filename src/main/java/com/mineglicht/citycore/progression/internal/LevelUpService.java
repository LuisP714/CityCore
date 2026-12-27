package com.mineglicht.citycore.progression.internal;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.function.ToLongFunction;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.bukkit.event.Event;

import com.mineglicht.citycore.cities.api.City;
import com.mineglicht.citycore.cities.api.CityService;
import com.mineglicht.citycore.cities.api.CityState;
import com.mineglicht.citycore.citizenship.api.CitizenshipService;
import com.mineglicht.citycore.economy.api.ChargeResult;
import com.mineglicht.citycore.economy.api.EconomyCosts;
import com.mineglicht.citycore.economy.api.EconomyService;
import com.mineglicht.citycore.jp.api.JpService;
import com.mineglicht.citycore.progression.api.events.CityLevelChanged;
import com.mineglicht.citycore.progression.internal.LevelRequirements.Requirement;

/**
 * Subir de nivel una ciudad (paso 7.1). Comprueba, en este orden:
 * 1. La ciudad existe, no se está eliminando y está Activa.
 * 2. Hay un nivel siguiente (cities.levels) con coste (economy.yml).
 * 3. Requisito de JP: de los ciudadanos activos, cuántos tienen los JP ganados
 *    en total que pide el nivel (ver LevelRequirements.Requirement).
 * 4. Cobra el coste del fondo de la ciudad y sube el nivel.
 *
 * Los JP de los ciudadanos activos que no están en memoria se leen de la base
 * de datos (en su hilo); el resto se hace en el hilo principal. Antes de cobrar
 * se vuelve a comprobar el paso 1 y que el nivel no haya cambiado mientras se
 * leía. Una ciudad que ya está subiendo rechaza otro intento (no se cobra dos veces).
 *
 * CityService y CitizenshipService se piden en cada uso: el módulo de ciudades
 * depende de este (sería un círculo).
 */
public class LevelUpService {

    /** Por qué no se pudo subir. */
    public enum Failure {
        CITY_NOT_FOUND, BEING_DELETED, NOT_ACTIVE, MAX_LEVEL, NO_COST, IN_PROGRESS,
        /** El nivel o el estado cambió mientras se comprobaba. */
        CHANGED,
        JP_MISSING, INSUFFICIENT_FUNDS, ERROR
    }

    /**
     * Cómo va la ciudad hacia el nivel siguiente.
     *
     * @param active     ciudadanos activos
     * @param required   cuántos de ellos deben tener requirement.minJp()
     * @param qualifying cuántos los tienen
     */
    public record Progress(int nextLevel, long cost, long fund, Requirement requirement,
                           int active, int required, int qualifying) {

        public boolean jpMet() {
            return qualifying >= required;
        }

        public boolean fundsMet() {
            return fund >= cost;
        }
    }

    /**
     * Resultado de un intento de subir.
     *
     * @param failure  null si subió
     * @param city     la ciudad (null si no existe)
     * @param progress el estado de los requisitos (null si falló antes de calcularlo)
     */
    public record Result(Failure failure, City city, int level, Progress progress) {

        public boolean success() {
            return failure == null;
        }
    }

    private static final long MILLIS_PER_DAY = 86_400_000L;

    private final CityLevelServiceImpl levels;
    private final LevelRequirements requirements;
    private final EconomyCosts costs;
    private final EconomyService economy;
    private final JpService jp;
    private final Supplier<Optional<CityService>> cities;
    private final Supplier<Optional<CitizenshipService>> citizenship;
    private final Predicate<UUID> online;
    private final ToLongFunction<UUID> lastSeen;
    private final LongSupplier nowMillis;
    private final Executor mainThread;
    private final Consumer<Event> events;
    private final Logger logger;
    private final Set<UUID> inProgress = new HashSet<>();

    /**
     * @param online     true si el jugador está conectado
     * @param lastSeen   última conexión del jugador en milisegundos (0 si nunca), de Paper
     * @param nowMillis  hora actual en milisegundos
     * @param mainThread ejecuta en el hilo principal (scheduler de Bukkit)
     * @param events     lanza un evento de Bukkit
     */
    public LevelUpService(CityLevelServiceImpl levels, LevelRequirements requirements, EconomyCosts costs,
                          EconomyService economy, JpService jp, Supplier<Optional<CityService>> cities,
                          Supplier<Optional<CitizenshipService>> citizenship, Predicate<UUID> online,
                          ToLongFunction<UUID> lastSeen, LongSupplier nowMillis, Executor mainThread,
                          Consumer<Event> events, Logger logger) {
        this.levels = levels;
        this.requirements = requirements;
        this.costs = costs;
        this.economy = economy;
        this.jp = jp;
        this.cities = cities;
        this.citizenship = citizenship;
        this.online = online;
        this.lastSeen = lastSeen;
        this.nowMillis = nowMillis;
        this.mainThread = mainThread;
        this.events = events;
        this.logger = logger;
    }

    /** Nivel más alto que existe (cities.levels). */
    public int maxLevel() {
        return requirements.maxLevel();
    }

    /** Nivel máximo del Gólem para una ciudad de ese nivel. */
    public int maxGolemLevel(int cityLevel) {
        return requirements.maxGolemLevel(cityLevel);
    }

    /** Coste de subir al nivel, o vacío si no tiene coste en economy.yml (no se puede subir). */
    public OptionalLong cost(int targetLevel) {
        return costs.cityLevelCost(targetLevel);
    }

    /**
     * Requisitos del nivel siguiente y cuánto cumple la ciudad. Termina en el hilo
     * principal. Llamar solo si la ciudad no está en el nivel máximo y el nivel
     * siguiente tiene coste.
     */
    public CompletableFuture<Progress> progress(UUID cityId) {
        int next = levels.getLevel(cityId) + 1;
        Requirement requirement = requirements.forLevel(next).orElseThrow(
                () -> new IllegalStateException("No existe el nivel " + next + " en cities.levels."));
        long cost = cost(next).orElseThrow(
                () -> new IllegalStateException("El nivel " + next + " no tiene coste en economy.yml."));
        List<UUID> active = activeCitizens(cityId);
        int required = requirement.requiredCitizens(active.size());
        if (requirement.none()) {
            // Sin requisito de JP: no hace falta leer nada.
            return CompletableFuture.completedFuture(
                    new Progress(next, cost, economy.getBalance(cityId), requirement, active.size(), 0, 0));
        }
        // handleAsync: tanto si la lectura sale bien como si falla, se sigue en el hilo principal.
        return jp.loadTotalsEarned(active).handleAsync((totals, error) -> {
            if (error != null) {
                throw new CompletionException(error);
            }
            int qualifying = count(totals, requirement.minJp());
            return new Progress(next, cost, economy.getBalance(cityId), requirement, active.size(), required,
                    qualifying);
        }, mainThread);
    }

    /** Intenta subir la ciudad un nivel. Termina en el hilo principal. */
    public CompletableFuture<Result> levelUp(UUID cityId) {
        Optional<Result> problem = check(cityId);
        if (problem.isPresent()) {
            return CompletableFuture.completedFuture(problem.get());
        }
        City city = city(cityId).orElseThrow();
        int startLevel = levels.getLevel(cityId);
        if (!inProgress.add(cityId)) {
            return CompletableFuture.completedFuture(new Result(Failure.IN_PROGRESS, city, startLevel, null));
        }
        CompletableFuture<Result> result;
        try {
            result = progress(cityId).thenApply(progress -> finish(cityId, startLevel, progress));
        } catch (RuntimeException e) {
            result = CompletableFuture.failedFuture(e);
        }
        return result.handle((done, error) -> {
            inProgress.remove(cityId);
            if (error != null) {
                logger.log(Level.SEVERE, "Progresión: error al subir de nivel " + city.name() + ".", error);
                return new Result(Failure.ERROR, city, startLevel, null);
            }
            return done;
        });
    }

    /**
     * Un admin fija el nivel (pruebas y correcciones): sin requisitos ni cobro.
     * Rechaza una ciudad en eliminación, una que está subiendo y un nivel que no existe.
     *
     * @return vacío si se cambió; si no, el motivo (CITY_NOT_FOUND, BEING_DELETED, IN_PROGRESS o MAX_LEVEL)
     */
    public Optional<Failure> setLevel(UUID cityId, int level) {
        Optional<City> found = city(cityId);
        if (found.isEmpty()) {
            return Optional.of(Failure.CITY_NOT_FOUND);
        }
        if (found.get().pendingDeletion()) {
            return Optional.of(Failure.BEING_DELETED);
        }
        if (inProgress.contains(cityId)) {
            return Optional.of(Failure.IN_PROGRESS);
        }
        if (level < CityLevelServiceImpl.INITIAL_LEVEL || level > requirements.maxLevel()) {
            return Optional.of(Failure.MAX_LEVEL);
        }
        int old = levels.setLevel(cityId, level);
        if (old != level) {
            logger.info("Progresión: un admin puso " + found.get().name() + " en el nivel " + level + " (antes "
                    + old + ").");
            events.accept(new CityLevelChanged(cityId, old, level));
        }
        return Optional.empty();
    }

    /** Ya en el hilo principal, con los requisitos calculados: comprobar otra vez, cobrar y subir. */
    private Result finish(UUID cityId, int startLevel, Progress progress) {
        Optional<Result> problem = check(cityId);
        if (problem.isPresent()) {
            return problem.get();
        }
        City city = city(cityId).orElseThrow();
        if (levels.getLevel(cityId) != startLevel) {
            return new Result(Failure.CHANGED, city, levels.getLevel(cityId), progress);
        }
        if (!progress.jpMet()) {
            return new Result(Failure.JP_MISSING, city, startLevel, progress);
        }
        ChargeResult charge = economy.charge(cityId, progress.cost(), "subir al nivel " + progress.nextLevel());
        if (charge == ChargeResult.INSUFFICIENT_FUNDS) {
            return new Result(Failure.INSUFFICIENT_FUNDS, city, startLevel, progress);
        }
        if (charge != ChargeResult.OK) {
            return new Result(Failure.ERROR, city, startLevel, progress);
        }
        int old = levels.setLevel(cityId, progress.nextLevel());
        logger.info("Progresión: " + city.name() + " sube al nivel " + progress.nextLevel() + " (coste "
                + progress.cost() + ", " + progress.qualifying() + " de " + progress.required()
                + " ciudadanos activos con " + progress.requirement().minJp() + " JP).");
        events.accept(new CityLevelChanged(cityId, old, progress.nextLevel()));
        return new Result(null, city, progress.nextLevel(), progress);
    }

    /** Pasos 1 y 2: vacío si se puede intentar subir. */
    private Optional<Result> check(UUID cityId) {
        Optional<City> found = city(cityId);
        int level = levels.getLevel(cityId);
        if (found.isEmpty()) {
            return Optional.of(new Result(Failure.CITY_NOT_FOUND, null, level, null));
        }
        City city = found.get();
        if (city.pendingDeletion()) {
            return Optional.of(new Result(Failure.BEING_DELETED, city, level, null));
        }
        if (city.state() != CityState.ACTIVE) {
            return Optional.of(new Result(Failure.NOT_ACTIVE, city, level, null));
        }
        if (level >= requirements.maxLevel()) {
            return Optional.of(new Result(Failure.MAX_LEVEL, city, level, null));
        }
        if (cost(level + 1).isEmpty()) {
            logger.warning("Progresión: el nivel " + (level + 1) + " existe en cities.levels pero no tiene coste en"
                    + " costs.city-level de economy.yml; no se puede subir.");
            return Optional.of(new Result(Failure.NO_COST, city, level, null));
        }
        return Optional.empty();
    }

    /**
     * Ciudadanos que cuentan para el requisito: conectados ahora, o que se conectaron
     * en los últimos cities.inactive-after-days días.
     */
    List<UUID> activeCitizens(UUID cityId) {
        Set<UUID> all = citizenship.get().map(service -> service.getCitizens(cityId)).orElse(Set.of());
        long cutoff = nowMillis.getAsLong() - requirements.inactiveAfterDays() * MILLIS_PER_DAY;
        return all.stream().filter(id -> online.test(id) || lastSeen.applyAsLong(id) >= cutoff).toList();
    }

    private static int count(Map<UUID, Long> totals, long minJp) {
        int result = 0;
        for (long total : totals.values()) {
            if (total >= minJp) {
                result++;
            }
        }
        return result;
    }

    private Optional<City> city(UUID cityId) {
        return cities.get().flatMap(service -> service.getCity(cityId));
    }
}
