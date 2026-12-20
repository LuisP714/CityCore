package com.mineglicht.citycore.cities.territory.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.mineglicht.citycore.cities.territory.api.Direction;
import com.mineglicht.citycore.cities.territory.api.Territory;
import com.mineglicht.citycore.cities.territory.internal.TerritoryOutline.Point;

/** Solo la geometría del borde: el dibujo con partículas necesita un servidor. */
class TerritoryOutlineTest {

    /** x 0..9, z 0..3: el borde va de x 0 a 10 y de z 0 a 4. */
    private static final Territory SMALL = new Territory("world", 0, 9, 0, 3);

    @Test
    void bordeSobreElLimiteExteriorConLasEsquinas() {
        List<Point> points = TerritoryOutline.perimeter(SMALL, 1, null);
        // Perímetro de 10 + 4 + 10 + 4 = 28 bloques: 28 puntos, sin repetir esquinas.
        assertEquals(28, points.size());
        Set<String> keys = new HashSet<>();
        points.forEach(p -> keys.add(p.x() + "," + p.z()));
        assertEquals(28, keys.size());
        for (String corner : List.of("0.0,0.0", "10.0,0.0", "0.0,4.0", "10.0,4.0")) {
            assertTrue(keys.contains(corner), corner);
        }
        assertTrue(points.stream().noneMatch(Point::highlight));
    }

    @Test
    void separacion() {
        List<Point> points = TerritoryOutline.perimeter(SMALL, 3, null);
        // Norte: x 0, 3, 6, 9, 10 (la esquina final siempre).
        List<Double> north = points.stream().filter(p -> p.z() == 0).map(Point::x).sorted().toList();
        assertEquals(List.of(0.0, 3.0, 6.0, 9.0, 10.0), north);
        assertTrue(points.size() < 28);
    }

    @Test
    void ladoNuevoMarcado() {
        List<Point> points = TerritoryOutline.perimeter(SMALL, 1, Direction.EAST);
        for (Point p : points) {
            assertEquals(p.x() == 10.0, p.highlight(), "Solo el lado este (x = 10) va marcado: " + p);
        }
        assertFalse(points.isEmpty());
    }

    @Test
    void separacionNoValida() {
        assertThrows(IllegalArgumentException.class, () -> TerritoryOutline.perimeter(SMALL, 0, null));
    }
}
