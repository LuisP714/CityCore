package com.mineglicht.citycore.infection.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.DoubleSupplier;

import org.junit.jupiter.api.Test;

import com.mineglicht.citycore.infection.internal.InfectionSettings.Call;

class ReinforcementPlannerTest {

    private static final long TICK_NANOS = 50_000_000L;

    /** Números "al azar" fijos, en orden. */
    private static DoubleSupplier dice(Double... values) {
        Iterator<Double> next = List.of(values).iterator();
        return next::next;
    }

    @Test
    void tiradaSegunLaProbabilidad() {
        Call call = new Call(35, 1, 2);
        assertEquals(0, ReinforcementPlanner.roll(call, 3, dice(0.35)));       // 35 o más: nadie
        assertEquals(1, ReinforcementPlanner.roll(call, 3, dice(0.34, 0.0)));  // llama: el mínimo
        assertEquals(2, ReinforcementPlanner.roll(call, 3, dice(0.0, 0.99)));  // llama: el máximo
    }

    @Test
    void sinPasarDelTopePorTirada() {
        assertEquals(2, ReinforcementPlanner.roll(new Call(100, 2, 3), 2, dice(0.0, 0.99)));
    }

    @Test
    void topeDeInfectadosCerca() {
        assertEquals(3, ReinforcementPlanner.allowed(3, 0, 8));
        assertEquals(2, ReinforcementPlanner.allowed(3, 6, 8));
        assertEquals(0, ReinforcementPlanner.allowed(3, 8, 8));
        assertEquals(0, ReinforcementPlanner.allowed(3, 12, 8));
    }

    @Test
    void enfriamientoPorJugador() {
        AtomicLong now = new AtomicLong(0);
        ReinforcementPlanner planner = new ReinforcementPlanner(now::get);
        UUID player = UUID.randomUUID();
        assertFalse(planner.onCooldown(player));
        planner.startCooldown(player, 600);
        assertTrue(planner.onCooldown(player));
        assertFalse(planner.onCooldown(UUID.randomUUID()));
        now.addAndGet(600 * TICK_NANOS);
        assertFalse(planner.onCooldown(player));
        planner.prune();
        assertEquals(0, planner.size());
    }
}
