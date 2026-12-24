package com.mineglicht.citycore.integration.region;

import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.plugin.Plugin;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.protection.flags.Flag;
import com.sk89q.worldguard.protection.flags.StateFlag;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedCuboidRegion;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;

/**
 * Región de cada ciudad con WorldGuard. Es la única clase que importa la API de WorldGuard:
 * si WorldGuard cambia, solo cambia esta clase.
 *
 * - Cada ciudad tiene una región llamada "citycore-<id de la ciudad>" (el id nunca cambia;
 *   el nombre de la ciudad sí podría). Ocupa toda la altura del mundo.
 * - En WorldGuard, dentro de una región solo sus miembros pueden construir y usar cosas
 *   (puertas, cofres...). Los ciudadanos de la ciudad son sus miembros (SYS-02).
 * - setProtection(false) pone en ALLOW los flags de region.siege-open-flags (por ejemplo,
 *   durante el saqueo de un asedio): cualquiera puede construir y abrir cofres.
 *   setProtection(true) los quita, y la región vuelve a "solo miembros".
 *
 * Las regiones de WorldGuard no chocan con las de Residence: los jugadores pueden crear las
 * suyas dentro de la ciudad.
 *
 * Todo en el hilo principal. Si WorldGuard no está activo, cada operación devuelve false y se
 * avisa en la consola. Si WorldGuard lanza un error, se escribe completo en la consola.
 */
public class WorldGuardRegionAdapter implements CityRegionAdapter {

    private static final String NAME_PREFIX = "citycore-";

    private final Server server;
    private final Supplier<List<String>> openFlags;
    private final Logger logger;

    /** @param openFlags flags de region.siege-open-flags (se leen en cada uso: cambian con /cc reload) */
    public WorldGuardRegionAdapter(Server server, Supplier<List<String>> openFlags, Logger logger) {
        this.server = server;
        this.openFlags = openFlags;
        this.logger = logger;
    }

    /** Nombre de la región de una ciudad en WorldGuard. */
    public static String regionName(UUID cityId) {
        return NAME_PREFIX + cityId;
    }

    /** Comprueba ya los flags de config.yml (al arrancar): lanza IllegalStateException si alguno no sirve. */
    public void validate() {
        for (String name : openFlags.get()) {
            if (!(WorldGuard.getInstance().getFlagRegistry().get(name) instanceof StateFlag)) {
                throw new IllegalStateException("'" + name + "' en 'region.siege-open-flags' de config.yml no es un "
                        + "flag de WorldGuard de tipo allow/deny (por ejemplo, build, interact, chest-access o use).");
            }
        }
    }

    @Override
    public boolean createRegion(UUID cityId, RegionBounds bounds) {
        return guarded("crear la región " + regionName(cityId) + " (" + bounds.describe() + ")", () -> {
            RegionManager manager = manager(bounds.world());
            if (manager == null) {
                return false;
            }
            String name = regionName(cityId);
            if (manager.getRegion(name) != null) {
                logger.warning("[WorldGuard] La ciudad " + cityId + " ya tiene región (" + name + ").");
                return false;
            }
            manager.addRegion(cuboid(name, bounds));
            return true;
        });
    }

    @Override
    public boolean resizeRegion(UUID cityId, RegionBounds bounds) {
        return guarded("cambiar la región " + regionName(cityId) + " a " + bounds.describe(), () -> {
            RegionManager manager = manager(bounds.world());
            if (manager == null) {
                return false;
            }
            ProtectedRegion old = manager.getRegion(regionName(cityId));
            if (old == null) {
                logger.warning("[WorldGuard] La ciudad " + cityId + " no tiene región que cambiar.");
                return false;
            }
            // En WorldGuard una región cúbica no cambia de tamaño: se crea otra con el mismo nombre,
            // se le copian miembros y flags, y al añadirla sustituye a la anterior.
            ProtectedCuboidRegion resized = cuboid(old.getId(), bounds);
            resized.copyFrom(old);
            manager.addRegion(resized);
            return true;
        });
    }

    @Override
    public boolean deleteRegion(UUID cityId) {
        return guarded("borrar la región " + regionName(cityId), () -> {
            if (!worldGuardActive()) {
                return false;
            }
            // No sabemos en qué mundo está: se busca en todos (son pocos).
            for (World world : server.getWorlds()) {
                RegionManager manager = manager(world);
                if (manager != null) {
                    manager.removeRegion(regionName(cityId));
                }
            }
            // Borrar algo que no existe cuenta como hecho: el resultado es el mismo (no hay región).
            return true;
        });
    }

    @Override
    public boolean setProtection(UUID cityId, boolean enabled) {
        return guarded((enabled ? "proteger" : "abrir") + " la región " + regionName(cityId), () -> {
            ProtectedRegion region = region(cityId);
            if (region == null) {
                return false;
            }
            for (String name : openFlags.get()) {
                Flag<?> flag = WorldGuard.getInstance().getFlagRegistry().get(name);
                if (!(flag instanceof StateFlag state)) {
                    logger.warning("[WorldGuard] '" + name + "' no es un flag allow/deny de WorldGuard.");
                    return false;
                }
                // null = sin flag: vuelve a lo normal de una región (solo los miembros).
                region.setFlag(state, enabled ? null : StateFlag.State.ALLOW);
            }
            return true;
        });
    }

    @Override
    public boolean hasRegion(UUID cityId) {
        return region(cityId) != null;
    }

    @Override
    public boolean addMember(UUID cityId, UUID playerId) {
        return guarded("añadir a " + playerId + " a la región " + regionName(cityId), () -> {
            ProtectedRegion region = region(cityId);
            if (region == null) {
                logger.warning("[WorldGuard] La ciudad " + cityId + " no tiene región: no se añadió al jugador "
                        + playerId + ".");
                return false;
            }
            region.getMembers().addPlayer(playerId);
            return true;
        });
    }

    @Override
    public boolean removeMember(UUID cityId, UUID playerId) {
        return guarded("quitar a " + playerId + " de la región " + regionName(cityId), () -> {
            ProtectedRegion region = region(cityId);
            if (region == null) {
                return worldGuardActive(); // sin región no hay nada que quitar (si WorldGuard está activo)
            }
            region.getMembers().removePlayer(playerId);
            return true;
        });
    }

    /** Ejecuta una operación; si WorldGuard lanza un error, se escribe en la consola y devuelve false. */
    private boolean guarded(String what, Supplier<Boolean> operation) {
        try {
            return operation.get();
        } catch (RuntimeException e) {
            logger.log(Level.WARNING, "[WorldGuard] Error de WorldGuard al " + what + ".", e);
            return false;
        }
    }

    /** La región de la ciudad en cualquier mundo, o null. */
    private ProtectedRegion region(UUID cityId) {
        if (!worldGuardActive()) {
            return null;
        }
        for (World world : server.getWorlds()) {
            RegionManager manager = manager(world);
            ProtectedRegion region = manager == null ? null : manager.getRegion(regionName(cityId));
            if (region != null) {
                return region;
            }
        }
        return null;
    }

    /**
     * Región cúbica con los límites del rectángulo y toda la altura del mundo.
     * Solo se llama después de manager(mundo), que ya comprobó que el mundo está cargado.
     */
    private ProtectedCuboidRegion cuboid(String name, RegionBounds bounds) {
        World world = server.getWorld(bounds.world());
        return new ProtectedCuboidRegion(name,
                BlockVector3.at(bounds.minX(), world.getMinHeight(), bounds.minZ()),
                BlockVector3.at(bounds.maxX(), world.getMaxHeight() - 1, bounds.maxZ()));
    }

    /** Las regiones de WorldGuard de un mundo, o null (con aviso) si no se puede. */
    private RegionManager manager(String worldName) {
        if (!worldGuardActive()) {
            return null;
        }
        World world = server.getWorld(worldName);
        if (world == null) {
            logger.warning("[WorldGuard] El mundo '" + worldName + "' no está cargado.");
            return null;
        }
        RegionManager manager = manager(world);
        if (manager == null) {
            logger.warning("[WorldGuard] El mundo '" + worldName + "' no tiene las regiones activadas en WorldGuard.");
        }
        return manager;
    }

    private static RegionManager manager(World world) {
        return WorldGuard.getInstance().getPlatform().getRegionContainer().get(BukkitAdapter.adapt(world));
    }

    private boolean worldGuardActive() {
        Plugin plugin = server.getPluginManager().getPlugin("WorldGuard");
        if (plugin == null || !plugin.isEnabled()) {
            logger.warning("[WorldGuard] WorldGuard no está activo: no se pudo tocar la región.");
            return false;
        }
        return true;
    }
}
