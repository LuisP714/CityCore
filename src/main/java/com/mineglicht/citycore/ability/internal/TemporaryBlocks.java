package com.mineglicht.citycore.ability.internal;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.plugin.Plugin;

import com.mineglicht.citycore.ability.internal.TemporaryBlockRepository.Row;
import com.mineglicht.citycore.core.storage.DatabaseProvider;

/**
 * Bloques que ponen las habilidades (Muro...) y que vuelven solos a como estaban.
 *
 * - Solo se ponen en aire o en bloques reemplazables (hierba, nieve fina, agua...):
 *   nunca se rompe nada de un jugador ni de una región.
 * - Mientras están puestos no se pueden romper, quemar, mover con pistones ni
 *   volar con explosiones (y nunca sueltan objetos: no se pueden granjear).
 * - Se apuntan en la base de datos (en su hilo) al ponerlos y se borran al
 *   quitarlos: si el servidor se apaga a mitad, se devuelven al arrancar.
 *
 * Hilo principal.
 */
public class TemporaryBlocks implements Listener {

    private record Key(UUID world, int x, int y, int z) {

        static Key of(Block block) {
            return new Key(block.getWorld().getUID(), block.getX(), block.getY(), block.getZ());
        }
    }

    /** Un bloque puesto: qué había antes (row) y qué se puso. */
    private record Placed(Row row, BlockData placed) {
    }

    private final Plugin plugin;
    private final DatabaseProvider database;
    private final TemporaryBlockRepository repository;
    private final Logger logger;
    private final Map<Key, Placed> active = new HashMap<>();

    public TemporaryBlocks(Plugin plugin, DatabaseProvider database, TemporaryBlockRepository repository,
                           Logger logger) {
        this.plugin = plugin;
        this.database = database;
        this.repository = repository;
        this.logger = logger;
    }

    /**
     * Pone el bloque en cada posición libre (aire o reemplazable) durante unos ticks.
     *
     * @return cuántos se pusieron
     */
    public int place(Collection<Block> blocks, BlockData data, long durationTicks) {
        List<Key> keys = new ArrayList<>();
        List<Row> rows = new ArrayList<>();
        for (Block block : blocks) {
            Key key = Key.of(block);
            if (active.containsKey(key) || !(block.getType().isAir() || block.isReplaceable())) {
                continue;
            }
            Row row = new Row(key.world(), key.x(), key.y(), key.z(), block.getBlockData().getAsString());
            block.setBlockData(data, false); // sin físicas: no despierta agua ni arena cercana
            active.put(key, new Placed(row, data));
            keys.add(key);
            rows.add(row);
        }
        if (!rows.isEmpty()) {
            database.execute(c -> repository.insertAll(c, rows)).exceptionally(error -> {
                logger.warning("Habilidades: no se pudieron apuntar bloques temporales: " + error.getMessage());
                return null;
            });
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> restore(keys), Math.max(1, durationTicks));
        }
        return rows.size();
    }

    /** true si el bloque es temporal (para que otras partes no lo traten como normal). */
    public boolean isTemporary(Block block) {
        return active.containsKey(Key.of(block));
    }

    /** Al apagar: devuelve todos los que queden. */
    public void restoreAll() {
        restore(List.copyOf(active.keySet()));
    }

    /**
     * Al arrancar: devuelve los que quedaron de antes de apagar (o de una caída).
     * Los de mundos que no están cargados se quedan apuntados para el próximo arranque.
     */
    public void recover(List<Row> leftovers) {
        Server server = plugin.getServer();
        List<Row> done = new ArrayList<>();
        for (Row row : leftovers) {
            World world = server.getWorld(row.world());
            if (world == null) {
                continue;
            }
            world.getBlockAt(row.x(), row.y(), row.z()).setBlockData(server.createBlockData(row.original()), false);
            done.add(row);
        }
        if (!done.isEmpty()) {
            logger.info("Habilidades: devueltos " + done.size() + " bloques temporales que quedaron puestos.");
            delete(done);
        }
    }

    private void restore(List<Key> keys) {
        Server server = plugin.getServer();
        List<Row> done = new ArrayList<>();
        for (Key key : keys) {
            Placed placed = active.get(key);
            World world = server.getWorld(key.world());
            if (placed == null || world == null) {
                continue; // ya devuelto, o su mundo no está cargado (se devolverá al arrancar)
            }
            active.remove(key);
            Block block = world.getBlockAt(key.x(), key.y(), key.z());
            BlockData current = block.getBlockData();
            // Solo si sigue siendo el nuestro (o quedó aire): no se pisa lo que haya hecho otro.
            if (current.matches(placed.placed()) || current.getMaterial().isAir()) {
                block.setBlockData(server.createBlockData(placed.row().original()), false);
            }
            done.add(placed.row());
        }
        delete(done);
    }

    private void delete(List<Row> rows) {
        if (rows.isEmpty()) {
            return;
        }
        database.execute(c -> repository.deleteAll(c, rows)).exceptionally(error -> {
            logger.warning("Habilidades: no se pudieron borrar bloques temporales de la tabla: "
                    + error.getMessage());
            return null;
        });
    }

    // ---------- Protección mientras están puestos ----------

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        if (isTemporary(event.getBlock())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onBurn(BlockBurnEvent event) {
        if (isTemporary(event.getBlock())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        if (!active.isEmpty()) {
            event.blockList().removeIf(this::isTemporary);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        if (!active.isEmpty()) {
            event.blockList().removeIf(this::isTemporary);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent event) {
        if (!active.isEmpty() && event.getBlocks().stream().anyMatch(this::isTemporary)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent event) {
        if (!active.isEmpty() && event.getBlocks().stream().anyMatch(this::isTemporary)) {
            event.setCancelled(true);
        }
    }
}
