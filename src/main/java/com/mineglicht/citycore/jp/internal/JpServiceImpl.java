package com.mineglicht.citycore.jp.internal;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Function;

import org.bukkit.event.Event;

import com.mineglicht.citycore.core.storage.AsyncSaver;
import com.mineglicht.citycore.core.storage.DatabaseProvider.SqlAction;
import com.mineglicht.citycore.jp.api.JpService;
import com.mineglicht.citycore.jp.api.SpendResult;
import com.mineglicht.citycore.jp.api.events.JpChanged;

/**
 * JP de cada jugador en memoria (saldo y total ganado); se guardan con el
 * AsyncSaver (solo los que cambian).
 *
 * Saldo y total ganado: el saldo baja al gastar; el total ganado (historial)
 * solo sube con add, que es como se ganan JP (obtención y /cc jp give). Las
 * correcciones de un admin (take y set) solo cambian el saldo.
 *
 * Cómo se cargan: los JP de cada jugador se leen al entrar al servidor (o cuando
 * un admin los consulta) y ya NO se sacan de memoria hasta el próximo reinicio.
 * Cuesta ~100 bytes por jugador, pero así lo que hay en memoria siempre es lo
 * correcto y la base de datos solo se escribe desde aquí: no hay carreras si
 * alguien sale y vuelve a entrar antes de que se guarden sus JP.
 *
 * Hilos: los cambios se hacen en el hilo principal. La carga al conectarse
 * ocurre en otro hilo y solo AÑADE jugadores que no estaban (putLoaded), por
 * eso el mapa es un ConcurrentHashMap.
 */
public class JpServiceImpl implements JpService, AsyncSaver.SaveParticipant {

    private final JpRepository repository;
    private final Consumer<Event> events;

    /** Por jugador, sus JP actuales. Las filas no cambian: cada cambio pone una nueva. */
    private final ConcurrentHashMap<UUID, JpRepository.Row> accounts = new ConcurrentHashMap<>();
    private final Set<UUID> dirty = new LinkedHashSet<>();
    private List<UUID> lastSnapshot = List.of();

    /** Lee de la base de datos (en su hilo) los JP de los jugadores dados. */
    private final Function<List<UUID>, CompletableFuture<Map<UUID, JpRepository.Row>>> loader;

    /** Sin acceso a la base de datos (pruebas): loadTotalsEarned solo sirve con jugadores cargados. */
    public JpServiceImpl(JpRepository repository, Consumer<Event> events) {
        this(repository, events, ids -> CompletableFuture.failedFuture(
                new IllegalStateException("Este JpService no tiene acceso a la base de datos.")));
    }

    /**
     * @param events lanza un evento de Bukkit (PluginManager::callEvent)
     * @param loader lee de la base de datos los JP de varios jugadores (para loadTotalsEarned)
     */
    public JpServiceImpl(JpRepository repository, Consumer<Event> events,
                         Function<List<UUID>, CompletableFuture<Map<UUID, JpRepository.Row>>> loader) {
        this.repository = repository;
        this.events = events;
        this.loader = loader;
    }

    /**
     * Guarda en memoria los JP leídos de la base de datos, salvo que el jugador
     * ya estuviera cargado (entonces manda lo que hay en memoria). Cualquier hilo.
     */
    public void putLoaded(JpRepository.Row loaded) {
        accounts.putIfAbsent(loaded.playerId(), new JpRepository.Row(loaded.playerId(),
                Math.max(0, loaded.balance()), Math.max(0, loaded.totalEarned())));
    }

    // ---------- JpService (API) ----------

    @Override
    public boolean isLoaded(UUID playerId) {
        return accounts.containsKey(playerId);
    }

    @Override
    public long getBalance(UUID playerId) {
        return account(playerId).balance();
    }

    @Override
    public long getTotalEarned(UUID playerId) {
        return account(playerId).totalEarned();
    }

    @Override
    public CompletableFuture<Map<UUID, Long>> loadTotalsEarned(Collection<UUID> playerIds) {
        List<UUID> missing = playerIds.stream().distinct().filter(id -> !accounts.containsKey(id)).toList();
        CompletableFuture<Void> loaded = missing.isEmpty()
                ? CompletableFuture.completedFuture(null)
                // Los leídos quedan cargados (como al consultar un admin): si mientras tanto
                // el jugador se conectó, putLoaded deja lo que ya hay en memoria.
                : loader.apply(missing).thenAccept(rows -> rows.values().forEach(this::putLoaded));
        return loaded.thenApply(ignored -> {
            Map<UUID, Long> totals = new HashMap<>();
            for (UUID id : playerIds) {
                JpRepository.Row row = accounts.get(id);
                totals.put(id, row == null ? 0L : row.totalEarned());
            }
            return totals;
        });
    }

    @Override
    public boolean meets(UUID playerId, long requirement) {
        return getBalance(playerId) >= requirement;
    }

    @Override
    public void add(UUID playerId, long amount, String reason) {
        requireNonNegative(amount);
        JpRepository.Row old = account(playerId);
        change(old, saturatedAdd(old.balance(), amount), saturatedAdd(old.totalEarned(), amount), reason);
    }

    @Override
    public SpendResult spend(UUID playerId, long amount, String reason) {
        requireNonNegative(amount);
        JpRepository.Row old = account(playerId);
        if (old.balance() < amount) {
            return SpendResult.INSUFFICIENT;
        }
        change(old, old.balance() - amount, old.totalEarned(), reason);
        return SpendResult.OK;
    }

    // ---------- Administración (solo dentro del módulo) ----------

    /** Quita hasta amount JP del saldo (sin bajar de 0). No toca el total ganado. Devuelve cuántos se quitaron. */
    public long take(UUID playerId, long amount, String reason) {
        requireNonNegative(amount);
        JpRepository.Row old = account(playerId);
        long removed = Math.min(old.balance(), amount);
        change(old, old.balance() - removed, old.totalEarned(), reason);
        return removed;
    }

    /** Fija el saldo. No toca el total ganado: es una corrección, no JP ganados. */
    public void set(UUID playerId, long balance, String reason) {
        requireNonNegative(balance);
        JpRepository.Row old = account(playerId);
        change(old, balance, old.totalEarned(), reason);
    }

    private JpRepository.Row account(UUID playerId) {
        JpRepository.Row account = accounts.get(playerId);
        if (account == null) {
            throw new IllegalStateException("Los JP de " + playerId + " no están cargados.");
        }
        return account;
    }

    private void change(JpRepository.Row old, long balance, long totalEarned, String reason) {
        if (old.balance() == balance && old.totalEarned() == totalEarned) {
            return;
        }
        UUID playerId = old.playerId();
        accounts.put(playerId, new JpRepository.Row(playerId, balance, totalEarned));
        dirty.add(playerId);
        if (old.balance() != balance) {
            events.accept(new JpChanged(playerId, old.balance(), balance, reason));
        }
    }

    /** Suma "saturada": si pasara del máximo de long, se queda en el máximo en vez de dar la vuelta a negativo. */
    private static long saturatedAdd(long value, long amount) {
        return value > Long.MAX_VALUE - amount ? Long.MAX_VALUE : value + amount;
    }

    private static void requireNonNegative(long amount) {
        if (amount < 0) {
            throw new IllegalArgumentException("La cantidad de JP no puede ser negativa: " + amount);
        }
    }

    // ---------- Guardado (AsyncSaver) ----------

    @Override
    public SqlAction snapshot() {
        if (dirty.isEmpty()) {
            return null;
        }
        List<JpRepository.Row> rows = new ArrayList<>();
        for (UUID id : dirty) {
            rows.add(accounts.get(id)); // nunca se saca a nadie: siempre está
        }
        lastSnapshot = new ArrayList<>(dirty);
        dirty.clear();
        return connection -> repository.saveAll(connection, rows);
    }

    @Override
    public void onSaveFailed() {
        dirty.addAll(lastSnapshot);
    }
}
