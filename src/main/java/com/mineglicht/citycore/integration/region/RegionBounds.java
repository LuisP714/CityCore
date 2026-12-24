package com.mineglicht.citycore.integration.region;

/**
 * Rectángulo de una región en el mundo, alineado con X y Z y con toda la altura
 * del mundo (como el territorio de una ciudad). Los límites son inclusivos.
 *
 * Es propio de las integraciones para no depender del módulo de ciudades.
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

    /** true si other queda entero dentro de este rectángulo (mismo mundo). */
    public boolean contains(RegionBounds other) {
        return world.equals(other.world)
                && other.minX >= minX && other.maxX <= maxX
                && other.minZ >= minZ && other.maxZ <= maxZ;
    }

    /** true si los dos rectángulos comparten al menos un bloque (mismo mundo). */
    public boolean intersects(RegionBounds other) {
        return world.equals(other.world)
                && other.minX <= maxX && other.maxX >= minX
                && other.minZ <= maxZ && other.maxZ >= minZ;
    }

    /** Texto para la consola: "mundo x 1..10, z 5..20". */
    public String describe() {
        return world + " x " + minX + ".." + maxX + ", z " + minZ + ".." + maxZ;
    }
}
