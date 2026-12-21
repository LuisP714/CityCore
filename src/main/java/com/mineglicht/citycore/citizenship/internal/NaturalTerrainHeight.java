package com.mineglicht.citycore.citizenship.internal;

import org.bukkit.Chunk;
import org.bukkit.HeightMap;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

/**
 * Altura del terreno natural de cada columna (paso 4.2), para la regla de
 * profundidad de la fase inicial.
 *
 * Por qué no se usa HeightMap.WORLD_SURFACE_WG: Minecraft solo conserva los mapas
 * de altura "WG" mientras genera el chunk. En un chunk ya generado se recalculan
 * con los bloques que hay ahora (construcciones y pozos incluidos), y la API de
 * Paper no da la altura que generó el mundo. Con la superficie actual, un jugador
 * que cava un pozo bajaría la "superficie" consigo y no tendría límite.
 *
 * Solución: se apunta la superficie una vez y ya no cambia. Se guarda en los datos
 * del propio chunk (PersistentDataContainer, como los minerales colocados de JP):
 * 256 números, uno por columna.
 * - Chunk nuevo: al generarse (ChunkLoadEvent con isNewChunk), antes de que nadie
 *   construya. Es exacto.
 * - Chunk que ya existía: la primera vez que se necesita (un jugador en fase inicial
 *   rompe un bloque en él). Si ya había construcciones o pozos, el valor sale desviado.
 *
 * Mapa de altura usado: MOTION_BLOCKING_NO_LEAVES (sin hojas de árboles; el agua
 * cuenta como superficie, igual que en WORLD_SURFACE_WG).
 * Se usa desde el hilo principal (toca bloques del mundo).
 */
public class NaturalTerrainHeight {

    static final HeightMap HEIGHT_MAP = HeightMap.MOTION_BLOCKING_NO_LEAVES;
    /** Un chunk mide 16 × 16 columnas (es la forma del mundo de Minecraft, no un valor de juego). */
    private static final int CHUNK_SIZE = 16;
    private static final int COLUMNS = CHUNK_SIZE * CHUNK_SIZE;

    private final NamespacedKey key;

    /** @param key clave de los datos en el chunk (citycore:natural-height) */
    public NaturalTerrainHeight(NamespacedKey key) {
        this.key = key;
    }

    /** Altura natural de la columna del bloque. Si el chunk aún no la tenía, la apunta ahora. */
    public int heightAt(Block block) {
        int[] heights = recordIfMissing(block.getChunk());
        return heights[index(block.getX(), block.getZ())];
    }

    /** Apunta la superficie actual del chunk si aún no tenía altura natural. Devuelve las alturas guardadas. */
    public int[] recordIfMissing(Chunk chunk) {
        PersistentDataContainer data = chunk.getPersistentDataContainer();
        int[] heights = data.get(key, PersistentDataType.INTEGER_ARRAY);
        if (heights != null && heights.length == COLUMNS) {
            return heights;
        }
        heights = new int[COLUMNS];
        World world = chunk.getWorld();
        int baseX = chunk.getX() * CHUNK_SIZE;
        int baseZ = chunk.getZ() * CHUNK_SIZE;
        for (int dx = 0; dx < CHUNK_SIZE; dx++) {
            for (int dz = 0; dz < CHUNK_SIZE; dz++) {
                heights[index(dx, dz)] = world.getHighestBlockYAt(baseX + dx, baseZ + dz, HEIGHT_MAP);
            }
        }
        data.set(key, PersistentDataType.INTEGER_ARRAY, heights);
        return heights;
    }

    /** Posición de la columna dentro del chunk (x y z de 0 a 15; vale con coordenadas del mundo, también negativas). */
    static int index(int x, int z) {
        return ((x & (CHUNK_SIZE - 1)) * CHUNK_SIZE) + (z & (CHUNK_SIZE - 1));
    }

    /**
     * true si el bloque está a más de maxDepth bloques bajo el terreno natural.
     * Ejemplo con maxDepth 30 y superficie en Y 64: se puede minar hasta Y 34; Y 33 ya no.
     */
    static boolean isTooDeep(int blockY, int naturalY, int maxDepth) {
        return naturalY - blockY > maxDepth;
    }
}
