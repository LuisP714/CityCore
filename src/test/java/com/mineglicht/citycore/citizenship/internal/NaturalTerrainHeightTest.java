package com.mineglicht.citycore.citizenship.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

class NaturalTerrainHeightTest {

    @Test
    void cadaColumnaTieneSuPosicion() {
        Set<Integer> seen = new HashSet<>();
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                int index = NaturalTerrainHeight.index(x, z);
                assertTrue(index >= 0 && index < 256);
                seen.add(index);
            }
        }
        assertEquals(256, seen.size(), "Sin dos columnas en la misma posición");
    }

    @Test
    void funcionaConCoordenadasDelMundoYNegativas() {
        assertEquals(NaturalTerrainHeight.index(3, 5), NaturalTerrainHeight.index(16 + 3, 32 + 5));
        // x = -1 es la última columna (15) del chunk -1.
        assertEquals(NaturalTerrainHeight.index(15, 15), NaturalTerrainHeight.index(-1, -1));
        assertEquals(NaturalTerrainHeight.index(0, 0), NaturalTerrainHeight.index(-16, -16));
    }

    @Test
    void reglaDeProfundidad() {
        // Superficie en Y 64 y máximo 30: se puede minar hasta Y 34.
        assertFalse(NaturalTerrainHeight.isTooDeep(64, 64, 30));
        assertFalse(NaturalTerrainHeight.isTooDeep(34, 64, 30));
        assertTrue(NaturalTerrainHeight.isTooDeep(33, 64, 30));
        // Por encima de la superficie (una colina construida, un árbol) nunca es demasiado hondo.
        assertFalse(NaturalTerrainHeight.isTooDeep(90, 64, 30));
        // Con 0 solo se puede minar desde la superficie hacia arriba.
        assertFalse(NaturalTerrainHeight.isTooDeep(64, 64, 0));
        assertTrue(NaturalTerrainHeight.isTooDeep(63, 64, 0));
        // Alturas negativas (bajo Y 0).
        assertTrue(NaturalTerrainHeight.isTooDeep(-20, 20, 30));
        assertFalse(NaturalTerrainHeight.isTooDeep(-10, 20, 30));
    }
}
