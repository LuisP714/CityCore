package com.mineglicht.citycore.cities.territory.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class TerritoryTest {

    private static final Territory LUGO = new Territory("world", 0, 49, 0, 49); // 50×50

    @Test
    void medidasInclusivas() {
        assertEquals(50, LUGO.width());
        assertEquals(50, LUGO.length());
    }

    @Test
    void centradoParEImpar() {
        assertEquals(new Territory("world", -25, 24, -25, 24), Territory.centered("world", 0, 0, 50, 50));
        assertEquals(new Territory("world", 95, 105, -3, 3), Territory.centered("world", 100, 0, 11, 7));
    }

    @Test
    void contieneSusBordes() {
        assertTrue(LUGO.contains("world", 0, 0));
        assertTrue(LUGO.contains("world", 49, 49));
        assertFalse(LUGO.contains("world", 50, 0));
        assertFalse(LUGO.contains("world_nether", 10, 10));
    }

    @Test
    void choques() {
        Territory pegado = new Territory("world", 50, 99, 0, 49);
        Territory solapado = new Territory("world", 49, 99, 0, 49);
        Territory esquina = new Territory("world", 50, 99, 50, 99);

        assertFalse(LUGO.conflictsWith(pegado, 0), "Lado con lado se permite con distancia 0");
        assertTrue(LUGO.conflictsWith(solapado, 0));
        assertFalse(LUGO.conflictsWith(esquina, 0));
        assertTrue(LUGO.conflictsWith(pegado, 1), "Con distancia 1 debe quedar un bloque libre");
        assertFalse(LUGO.conflictsWith(new Territory("world", 51, 99, 0, 49), 1));
        assertFalse(LUGO.conflictsWith(new Territory("world_nether", 0, 49, 0, 49), 0), "Otro mundo");
    }

    @Test
    void expandirCadaLado() {
        assertEquals(new Territory("world", 0, 49, -10, 49), LUGO.expand(Direction.NORTH, 10));
        assertEquals(new Territory("world", 0, 49, 0, 59), LUGO.expand(Direction.SOUTH, 10));
        assertEquals(new Territory("world", -10, 49, 0, 49), LUGO.expand(Direction.WEST, 10));
        assertEquals(new Territory("world", 0, 59, 0, 49), LUGO.expand(Direction.EAST, 10));
        assertThrows(IllegalArgumentException.class, () -> LUGO.expand(Direction.NORTH, 0));
    }

    @Test
    void ladoQueAvanza() {
        Territory rectangulo = new Territory("world", 0, 29, 0, 9); // 30 de ancho, 10 de largo
        assertEquals(30, rectangulo.sideLength(Direction.NORTH));
        assertEquals(30, rectangulo.sideLength(Direction.SOUTH));
        assertEquals(10, rectangulo.sideLength(Direction.EAST));
        assertEquals(10, rectangulo.sideLength(Direction.WEST));
    }

    @Test
    void limitesNoValidos() {
        assertThrows(IllegalArgumentException.class, () -> new Territory("world", 10, 0, 0, 10));
        assertThrows(IllegalArgumentException.class, () -> Territory.centered("world", 0, 0, 0, 10));
    }

    @Test
    void distanciaAlBorde() {
        Territory t = new Territory("world", 0, 49, 0, 49); // bloques 0..49: el borde exterior está en 50
        assertEquals(0, t.distanceTo(25, 25));     // dentro
        assertEquals(0, t.distanceTo(50, 10));     // justo en el borde este
        assertEquals(10, t.distanceTo(60, 10));    // al este
        assertEquals(5, t.distanceTo(20, -5));     // al norte
        assertEquals(5, t.distanceTo(53, 54), 1e-9); // en diagonal: 3 y 4 → 5
    }
}
