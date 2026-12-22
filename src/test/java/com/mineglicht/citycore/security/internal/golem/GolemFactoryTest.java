package com.mineglicht.citycore.security.internal.golem;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

class GolemFactoryTest {

    private static final double EPSILON = 1e-9;

    @Test
    void losSecundariosQuedanAlRadioIndicado() {
        List<GolemFactory.Point> points = GolemFactory.ring(100, -50, 5, 6);

        assertEquals(5, points.size());
        for (GolemFactory.Point point : points) {
            assertEquals(6, Math.hypot(point.x() - 100, point.z() + 50), EPSILON);
        }
    }

    @Test
    void dosSecundariosQuedanEnLadosOpuestos() {
        List<GolemFactory.Point> points = GolemFactory.ring(0, 0, 2, 6);

        assertEquals(6, points.get(0).x(), EPSILON);   // este
        assertEquals(0, points.get(0).z(), EPSILON);
        assertEquals(-6, points.get(1).x(), EPSILON);  // oeste
        assertEquals(0, points.get(1).z(), EPSILON);
    }

    @Test
    void sinSecundariosNoHayPosiciones() {
        assertTrue(GolemFactory.ring(0, 0, 0, 6).isEmpty());
    }
}
