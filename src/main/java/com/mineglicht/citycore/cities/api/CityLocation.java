package com.mineglicht.citycore.cities.api;

/**
 * Una posición guardada (por ejemplo, el spawn de una ciudad).
 *
 * Se usa en vez de la Location de Bukkit porque esta se puede modificar y va
 * unida a un mundo cargado; esta es inmutable y solo guarda el nombre del mundo.
 */
public record CityLocation(String world, double x, double y, double z, float yaw, float pitch) {

    public CityLocation {
        if (world == null || world.isBlank()) {
            throw new IllegalArgumentException("La posición necesita un mundo.");
        }
    }

    /** Coordenadas redondeadas para mostrar: "world 100, 64, -20". */
    public String describe() {
        return world + " " + Math.round(x) + ", " + Math.round(y) + ", " + Math.round(z);
    }
}
