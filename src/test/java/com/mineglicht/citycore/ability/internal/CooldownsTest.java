package com.mineglicht.citycore.ability.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;

class CooldownsTest {

    private static final long TICK_NANOS = 50_000_000L;

    private final AtomicLong now = new AtomicLong(1_000);
    private final Cooldowns cooldowns = new Cooldowns(now::get);
    private final UUID caster = UUID.randomUUID();

    @Test
    void sinEnfriamientoEstaLista() {
        assertEquals(0, cooldowns.remainingNanos(caster, "lentitud"));
    }

    @Test
    void elEnfriamientoCuentaHastaCero() {
        cooldowns.start(caster, "lentitud", 20);
        assertEquals(20 * TICK_NANOS, cooldowns.remainingNanos(caster, "lentitud"));
        now.addAndGet(5 * TICK_NANOS);
        assertEquals(15 * TICK_NANOS, cooldowns.remainingNanos(caster, "lentitud"));
        now.addAndGet(100 * TICK_NANOS);
        assertEquals(0, cooldowns.remainingNanos(caster, "lentitud"));
    }

    @Test
    void cadaHabilidadYCadaLanzadorVanAparte() {
        cooldowns.start(caster, "lentitud", 20);
        assertEquals(0, cooldowns.remainingNanos(caster, "muro"));
        assertEquals(0, cooldowns.remainingNanos(UUID.randomUUID(), "lentitud"));
    }

    @Test
    void ceroTicksNoGuardaNada() {
        cooldowns.start(caster, "lentitud", 0);
        assertEquals(0, cooldowns.size());
    }

    @Test
    void clearOlvidaAlLanzador() {
        cooldowns.start(caster, "lentitud", 20);
        cooldowns.clear(caster);
        assertEquals(0, cooldowns.remainingNanos(caster, "lentitud"));
    }

    @Test
    void pruneBorraSoloLosTerminados() {
        UUID other = UUID.randomUUID();
        cooldowns.start(caster, "lentitud", 10);
        cooldowns.start(other, "lentitud", 100);
        now.addAndGet(20 * TICK_NANOS);
        cooldowns.prune();
        assertEquals(1, cooldowns.size());
        assertEquals(80 * TICK_NANOS, cooldowns.remainingNanos(other, "lentitud"));
    }
}
