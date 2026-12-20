package com.mineglicht.citycore.cities.territory.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import com.mineglicht.citycore.cities.territory.api.Direction;

class DirectionResolverTest {

    @Test
    void cardinalesExactos() {
        assertEquals(Direction.SOUTH, DirectionResolver.fromYaw(0));
        assertEquals(Direction.WEST, DirectionResolver.fromYaw(90));
        assertEquals(Direction.NORTH, DirectionResolver.fromYaw(180));
        assertEquals(Direction.EAST, DirectionResolver.fromYaw(270));
    }

    @Test
    void yawNegativoOMayorQue360() {
        assertEquals(Direction.EAST, DirectionResolver.fromYaw(-90));
        assertEquals(Direction.NORTH, DirectionResolver.fromYaw(-180));
        assertEquals(Direction.WEST, DirectionResolver.fromYaw(450));
        assertEquals(Direction.SOUTH, DirectionResolver.fromYaw(-720));
    }

    @Test
    void laMasCercana() {
        assertEquals(Direction.SOUTH, DirectionResolver.fromYaw(44.9f));
        assertEquals(Direction.WEST, DirectionResolver.fromYaw(45)); // en el límite gana la siguiente
        assertEquals(Direction.SOUTH, DirectionResolver.fromYaw(-44.9f));
        assertEquals(Direction.SOUTH, DirectionResolver.fromYaw(359));
        assertEquals(Direction.NORTH, DirectionResolver.fromYaw(-170));
    }
}
