package com.mineglicht.citycore.ability.internal.catalog;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.bukkit.Location;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.Test;


/** Quién está sobre la línea de la Zona de fuego (largo 10, medio ancho 1, alto 1.5, hacia +X). */
class FireZoneLineTest {

    private static final Location START = new Location(null, 0, 64, 0);
    private static final Vector EAST = new Vector(1, 0, 0);

    private static boolean on(double x, double y, double z) {
        return FireZoneAbility.onLine(new Location(null, x, y, z), START, EAST, 10, 1, 1.5);
    }

    @Test
    void dentroDeLaLinea() {
        assertTrue(on(0, 64, 0));
        assertTrue(on(5, 64, 0.9));
        assertTrue(on(10, 65, -1));
    }

    @Test
    void fueraDeLaLinea() {
        assertFalse(on(-0.5, 64, 0)); // detrás de quien la lanza
        assertFalse(on(10.5, 64, 0)); // pasado el final
        assertFalse(on(5, 64, 1.2));  // demasiado a un lado
        assertFalse(on(5, 66, 0));    // demasiado alto
    }
}
