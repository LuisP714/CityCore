package com.mineglicht.citycore.cities.territory.internal;

import com.mineglicht.citycore.cities.territory.api.Direction;

/**
 * Convierte el yaw del jugador (hacia dónde mira en horizontal) en la dirección
 * cardinal más cercana. El pitch (mirar arriba o abajo) no cuenta.
 *
 * En Minecraft: yaw 0 = sur, 90 = oeste, 180 = norte, 270 (o -90) = este.
 * El yaw puede venir negativo o pasar de 360, por eso se normaliza.
 */
public final class DirectionResolver {

    /** En el orden del yaw: 0°, 90°, 180°, 270°. */
    private static final Direction[] BY_QUARTER = {Direction.SOUTH, Direction.WEST, Direction.NORTH, Direction.EAST};

    private DirectionResolver() {
    }

    public static Direction fromYaw(float yaw) {
        double normalized = ((yaw % 360) + 360) % 360; // 0 <= normalized < 360
        // Cada dirección cubre 45° a cada lado; en el límite exacto (45°, 135°...) gana la siguiente.
        int quarter = (int) Math.floor((normalized + 45) / 90) % 4;
        return BY_QUARTER[quarter];
    }
}
