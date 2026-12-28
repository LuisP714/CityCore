package com.mineglicht.citycore.infection.internal;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.DoubleSupplier;
import java.util.function.LongSupplier;

import com.mineglicht.citycore.infection.internal.InfectionSettings.Call;

/**
 * Cuántos refuerzos llegan: la tabla de cada tier y los topes. Sin Bukkit, para poder
 * probarlo. Guarda en memoria el enfriamiento por jugador (un reinicio lo borra). Hilo principal.
 */
public class ReinforcementPlanner {

    /** Nanosegundos de un tick (50 ms). */
    private static final long TICK_NANOS = 50_000_000L;

    private final LongSupplier nanoTime;
    /** Jugador → momento (nanoTime) en que pueden volver a llamarse refuerzos contra él. */
    private final Map<UUID, Long> readyAt = new HashMap<>();

    /** @param nanoTime reloj (System::nanoTime; en las pruebas, uno falso) */
    public ReinforcementPlanner(LongSupplier nanoTime) {
        this.nanoTime = nanoTime;
    }

    /** true si contra ese jugador aún no pueden llegar refuerzos. */
    public boolean onCooldown(UUID playerId) {
        Long ready = readyAt.get(playerId);
        return ready != null && ready - nanoTime.getAsLong() > 0;
    }

    public void startCooldown(UUID playerId, long ticks) {
        if (ticks > 0) {
            readyAt.put(playerId, nanoTime.getAsLong() + ticks * TICK_NANOS);
        }
    }

    /** Borra los enfriamientos terminados. */
    public void prune() {
        long now = nanoTime.getAsLong();
        readyAt.values().removeIf(ready -> ready - now <= 0);
    }

    /**
     * Tirada: 0 si no llama a nadie; si llama, entre min y max (sin pasar de maxPerRoll).
     *
     * @param random número al azar entre 0 (incluido) y 1 (excluido); se usa dos veces
     */
    public static int roll(Call call, int maxPerRoll, DoubleSupplier random) {
        if (call == null || random.getAsDouble() * 100 >= call.chance()) {
            return 0;
        }
        int count = call.min() + (int) (random.getAsDouble() * (call.max() - call.min() + 1));
        return Math.min(Math.min(count, call.max()), maxPerRoll);
    }

    /** Cuántos pueden llegar sin pasar del tope de infectados cerca (0 si ya está lleno). */
    public static int allowed(int wanted, int infectedNearby, int maxInfectedNearby) {
        return Math.max(0, Math.min(wanted, maxInfectedNearby - infectedNearby));
    }

    /** Número de jugadores con enfriamiento (para las pruebas). */
    int size() {
        return readyAt.size();
    }
}
