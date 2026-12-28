package com.mineglicht.citycore.ability.internal;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.function.LongSupplier;

/**
 * Enfriamientos por quien lanza y habilidad, solo en memoria (un reinicio los
 * borra: no pasa nada). Hilo principal.
 *
 * Los de mobs que ya murieron se borran con prune(), que el módulo llama cada
 * cierto tiempo: así el mapa no crece con cada infectado que lanzó algo.
 */
public class Cooldowns {

    private final LongSupplier nanoTime;
    /** Por quien lanza: habilidad → momento (System.nanoTime) en que vuelve a estar lista. */
    private final Map<UUID, Map<String, Long>> readyAt = new HashMap<>();

    /** @param nanoTime reloj (System::nanoTime; en las pruebas, uno falso) */
    public Cooldowns(LongSupplier nanoTime) {
        this.nanoTime = nanoTime;
    }

    /** Nanosegundos que faltan (0 si está lista). */
    public long remainingNanos(UUID casterId, String abilityId) {
        Map<String, Long> byAbility = readyAt.get(casterId);
        Long ready = byAbility == null ? null : byAbility.get(abilityId);
        if (ready == null) {
            return 0;
        }
        return Math.max(0, ready - nanoTime.getAsLong());
    }

    /** Empieza el enfriamiento (0 = ninguno). */
    public void start(UUID casterId, String abilityId, long ticks) {
        if (ticks <= 0) {
            return;
        }
        long nanos = ticks * 50_000_000L; // 1 tick = 50 ms
        readyAt.computeIfAbsent(casterId, id -> new HashMap<>()).put(abilityId, nanoTime.getAsLong() + nanos);
    }

    public void clear(UUID casterId) {
        readyAt.remove(casterId);
    }

    /** Borra los enfriamientos que ya terminaron. */
    public void prune() {
        long now = nanoTime.getAsLong();
        Iterator<Map<String, Long>> casters = readyAt.values().iterator();
        while (casters.hasNext()) {
            Map<String, Long> byAbility = casters.next();
            byAbility.values().removeIf(ready -> ready <= now);
            if (byAbility.isEmpty()) {
                casters.remove();
            }
        }
    }

    /** Número de lanzadores con algún enfriamiento (para las pruebas). */
    int size() {
        return readyAt.size();
    }
}
