package com.mineglicht.citycore.cities.territory.api;

/**
 * Territorio de una ciudad: rectángulo alineado con X y Z, con toda la altura
 * del mundo. Los límites son coordenadas de bloque INCLUSIVAS: un territorio
 * con minX = 0 y maxX = 49 mide 50 bloques de ancho.
 *
 * Ancho = eje X (oeste-este); largo = eje Z (norte-sur).
 */
public record Territory(String world, int minX, int maxX, int minZ, int maxZ) {

    public Territory {
        if (world == null || world.isBlank()) {
            throw new IllegalArgumentException("El territorio necesita un mundo.");
        }
        if (minX > maxX || minZ > maxZ) {
            throw new IllegalArgumentException("Límites de territorio no válidos: x " + minX + ".." + maxX
                    + ", z " + minZ + ".." + maxZ);
        }
    }

    /**
     * Rectángulo de width × length bloques centrado en el bloque (centerX, centerZ).
     * Si la medida es par, el bloque central queda justo al este/sur del centro exacto:
     * con 50 de ancho y centro 0, va de -25 a 24.
     */
    public static Territory centered(String world, int centerX, int centerZ, int width, int length) {
        if (width < 1 || length < 1) {
            throw new IllegalArgumentException("El territorio debe medir al menos 1×1 bloques.");
        }
        int minX = centerX - width / 2;
        int minZ = centerZ - length / 2;
        return new Territory(world, minX, minX + width - 1, minZ, minZ + length - 1);
    }

    /** Bloques de oeste a este. */
    public int width() {
        return maxX - minX + 1;
    }

    /** Bloques de norte a sur. */
    public int length() {
        return maxZ - minZ + 1;
    }

    /** true si el bloque (x, z) de ese mundo está dentro. */
    public boolean contains(String world, int x, int z) {
        return this.world.equals(world) && x >= minX && x <= maxX && z >= minZ && z <= maxZ;
    }

    /**
     * Distancia en horizontal desde el punto (x, z) hasta el borde del territorio
     * (0 si está dentro). No mira el mundo: el que llama compara antes el mundo.
     */
    public double distanceTo(double x, double z) {
        // Los bloques son inclusivos: el borde exterior está en maxX + 1.
        double dx = Math.max(0, Math.max(minX - x, x - (maxX + 1)));
        double dz = Math.max(0, Math.max(minZ - z, z - (maxZ + 1)));
        return Math.sqrt(dx * dx + dz * dz);
    }

    /**
     * true si los dos territorios se tocan o quedan a menos de gap bloques libres
     * entre ellos. Con gap = 0 pueden estar pegados (lado con lado) pero no solaparse.
     * En mundos distintos nunca chocan.
     */
    public boolean conflictsWith(Territory other, int gap) {
        if (!world.equals(other.world)) {
            return false;
        }
        // Se agranda el otro gap bloques por cada lado y se mira si se solapan.
        return minX <= other.maxX + gap && other.minX - gap <= maxX
                && minZ <= other.maxZ + gap && other.minZ - gap <= maxZ;
    }

    /**
     * Largo del lado que avanza hacia esa dirección: al norte o al sur avanza
     * el lado que va de oeste a este (el ancho); al este o al oeste, el largo.
     */
    public int sideLength(Direction direction) {
        return switch (direction) {
            case NORTH, SOUTH -> width();
            case EAST, WEST -> length();
        };
    }

    /** El mismo territorio con el lado de esa dirección movido blocks bloques hacia fuera. */
    public Territory expand(Direction direction, int blocks) {
        if (blocks < 1) {
            throw new IllegalArgumentException("La expansión debe ser de al menos 1 bloque.");
        }
        return switch (direction) {
            case NORTH -> new Territory(world, minX, maxX, minZ - blocks, maxZ);
            case SOUTH -> new Territory(world, minX, maxX, minZ, maxZ + blocks);
            case WEST -> new Territory(world, minX - blocks, maxX, minZ, maxZ);
            case EAST -> new Territory(world, minX, maxX + blocks, minZ, maxZ);
        };
    }

    /** "50×50 (x -25..24, z -25..24)" */
    public String describe() {
        return width() + "×" + length() + " (x " + minX + ".." + maxX + ", z " + minZ + ".." + maxZ + ")";
    }
}
