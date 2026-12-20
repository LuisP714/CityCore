package com.mineglicht.citycore.integration.residence;

/**
 * Rectángulo de una región en el mundo, alineado con X y Z y con toda la altura
 * del mundo (como el territorio de una ciudad). Los límites son inclusivos.
 *
 * Es propio de esta integración para no depender del módulo de ciudades
 * (residence solo depende de core).
 */
public record RegionBounds(String world, int minX, int maxX, int minZ, int maxZ) {

    public RegionBounds {
        if (world == null || world.isBlank()) {
            throw new IllegalArgumentException("La región necesita un mundo.");
        }
        if (minX > maxX || minZ > maxZ) {
            throw new IllegalArgumentException("Límites de región no válidos: x " + minX + ".." + maxX
                    + ", z " + minZ + ".." + maxZ);
        }
    }
}
