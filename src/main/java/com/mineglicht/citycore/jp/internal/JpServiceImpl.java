package com.mineglicht.citycore.jp.internal;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

import org.bukkit.event.Event;

import com.mineglicht.citycore.core.storage.AsyncSaver;
import com.mineglicht.citycore.core.storage.DatabaseProvider.SqlAction;
import com.mineglicht.citycore.jp.api.JpService;
import com.mineglicht.citycore.jp.api.SpendResult;
import com.mineglicht.citycore.jp.api.events.JpChanged;

/**
 * Saldos de JP en memoria; se guardan con el AsyncSaver (solo los que cambian).
 *
 * Cómo se cargan: el saldo de cada jugador se lee al entrar al servidor (o cuando
 * un admin lo consulta) y ya NO se saca de memoria hasta el próximo reinicio.
 * Cuesta ~100 bytes por jugador, pero así lo que hay en memoria siempre es lo
 * correcto y la base de datos solo se escribe desde aquí: no hay carreras si
 * alguien sale y vuelve a entrar antes de que se guarde su saldo.
 *
 * Hilos: los cambios se hacen en el hilo principal. La carga al conectarse
 * ocurre en otro hilo y solo AÑADE jugadores que no estaban (putLoaded), por
 * eso el mapa es un ConcurrentHashMap.
 */
public class JpServiceImpl implements JpService, AsyncSaver.SaveParticipant {

    private final JpRepository repository;
    private final Consumer<Event> events;

    private final ConcurrentHashMap<UUID, Long> balances = new ConcurrentHashMap<>();
    private final Set<UUID> dirty = new LinkedHashSet<>();
    private List<UUID> lastSnapshot = List.of();

    /** @param events lanza un evento de Bukkit (PluginManager::callEvent) */
    public JpServiceImpl(JpRepository repository, Consumer<Event> events) {
        this.repository = repository;
        this.events = events;
    }

    /**
     * Guarda en memoria el saldo leído de la base de datos, salvo que el jugador
     * ya estuviera cargado (entonces manda lo que hay en memoria). Cualquier hilo.
     */
    public void putLoaded(UUID playerId, long balance) {
        balances.putIfAbsent(playerId, Math.max(0, balance));
    }

    // ---------- JpService (API) ----------

    @Override
    public boolean isLoaded(UUID playerId) {
        return balances.containsKey(playerId);
    }

    @Override
    public long getBalance(UUID playerId) {
        Long balance = balances.get(playerId);
        if (balance == null) {
            throw new IllegalStateException("El saldo de JP de " + playerId + " no está cargado.");
        }
        return balance;
    }

    @Override
    public boolean meets(UUID playerId, long requirement) {
        return getBalance(playerId) >= requirement;
    }

    @Override
    public void add(UUID playerId, long amount, String reason) {
        requireNonNegative(amount);
        long old = getBalance(playerId);
        // Suma "saturada": si pasara del máximo de long, se queda en el máximo en vez de dar la vuelta a negativo.
        long updated = old > Long.MAX_VALUE - amount ? Long.MAX_VALUE : old + amount;
        change(playerId, old, updated, reason);
    }

    @Override
    public SpendResult spend(UUID playerId, long amount, String reason) {
        requireNonNegative(amount);
        long old = getBalance(playerId);
        if (old < amount) {
            return SpendResult.INSUFFICIENT;
        }
        change(playerId, old, old - amount, reason);
        return SpendResult.OK;
    }

    // ---------- Administración (solo dentro del módulo) ----------

    /** Quita hasta amount JP (sin bajar de 0). Devuelve cuántos se quitaron. */
    public long take(UUID playerId, long amount, String reason) {
        requireNonNegative(amount);
        long old = getBalance(playerId);
        long removed = Math.min(old, amount);
        change(playerId, old, old - removed, reason);
        return removed;
    }

    /** Fija el saldo. */
    public void set(UUID playerId, long balance, String reason) {
        requireNonNegative(balance);
        change(playerId, getBalance(playerId), balance, reason);
    }

    private void change(UUID playerId, long old, long updated, String reason) {
        if (old == updated) {
            return;
        }
        balances.put(playerId, updated);
        dirty.add(playerId);
        events.accept(new JpChanged(playerId, old, updated, reason));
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
            rows.add(new JpRepository.Row(id, balances.get(id))); // nunca se saca a nadie: siempre está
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
