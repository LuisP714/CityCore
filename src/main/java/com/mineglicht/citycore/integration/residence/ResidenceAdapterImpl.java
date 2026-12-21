package com.mineglicht.citycore.integration.residence;

import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.logging.Logger;

import org.bukkit.Location;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.plugin.Plugin;

import com.bekvon.bukkit.residence.Residence;
import com.bekvon.bukkit.residence.containers.Flags;
import com.bekvon.bukkit.residence.protection.ClaimedResidence;
import com.bekvon.bukkit.residence.protection.CuboidArea;
import com.bekvon.bukkit.residence.protection.FlagPermissions.FlagState;
import com.bekvon.bukkit.residence.protection.ResidenceManager;

/**
 * Adaptador real con Residence 5.1.4.1 (paso 2.2b). Es la única clase que importa
 * la API de Residence: si Residence cambia, solo cambia esta clase.
 *
 * - Cada ciudad tiene una región llamada "citycore-<id de la ciudad>" (el id nunca
 *   cambia; el nombre de la ciudad sí podría). Su dueño son las "tierras del servidor"
 *   de Residence, no un jugador, y ocupa toda la altura del mundo.
 * - Se crea en modo admin: Residence no comprueba límites de jugador ni cobra.
 * - setProtection abre (TRUE) o cierra (FALSE) los flags de residence.protection-flags
 *   de config.yml para todos (por ejemplo, durante un asedio).
 * - addMember / removeMember dan o quitan a un jugador los flags de residence.member-flags
 *   en la región (los ciudadanos de la ciudad, SYS-02).
 *
 * Todo en el hilo principal. Si Residence no está activo, cada operación devuelve false
 * y se avisa en la consola, en vez de lanzar errores.
 */
public class ResidenceAdapterImpl implements ResidenceAdapter {

    private static final String NAME_PREFIX = "citycore-";

    private final Server server;
    private final Supplier<List<String>> protectionFlags;
    private final Supplier<List<String>> memberFlags;
    private final Logger logger;

    /**
     * @param protectionFlags flags de residence.protection-flags (se leen en cada uso: cambian con /cc reload)
     * @param memberFlags     flags de residence.member-flags, que recibe cada ciudadano en la región de su ciudad
     */
    public ResidenceAdapterImpl(Server server, Supplier<List<String>> protectionFlags,
                                Supplier<List<String>> memberFlags, Logger logger) {
        this.server = server;
        this.protectionFlags = protectionFlags;
        this.memberFlags = memberFlags;
        this.logger = logger;
    }

    /** Nombre de la región de una ciudad en Residence. */
    public static String regionName(UUID cityId) {
        return NAME_PREFIX + cityId;
    }

    /** Comprueba ya los flags de config.yml (al arrancar): lanza IllegalStateException si alguno no existe. */
    public void validate() {
        validateFlags("residence.protection-flags", protectionFlags.get());
        validateFlags("residence.member-flags", memberFlags.get());
    }

    private static void validateFlags(String key, List<String> flags) {
        for (String flag : flags) {
            if (Flags.getFlag(flag) == null) {
                throw new IllegalStateException("'" + flag + "' en '" + key + "' de config.yml "
                        + "no es un flag de Residence (por ejemplo, build, destroy, use o container).");
            }
        }
    }

    @Override
    public boolean createRegion(UUID cityId, RegionBounds bounds) {
        ResidenceManager manager = manager();
        if (manager == null) {
            return false;
        }
        String name = regionName(cityId);
        if (manager.getByName(name) != null) {
            logger.warning("[Residence] La ciudad " + cityId + " ya tiene región (" + name + ").");
            return false;
        }
        CuboidArea area = area(bounds);
        if (area == null) {
            return false;
        }
        boolean created = manager.addResidence(Residence.getInstance().getServerLandName(), name,
                area.getLowLocation(), area.getHighLocation());
        if (!created) {
            logger.warning("[Residence] Residence no creó la región " + name + " (" + describe(bounds)
                    + "). ¿Choca con otra región de Residence?");
        }
        return created;
    }

    @Override
    public boolean resizeRegion(UUID cityId, RegionBounds bounds) {
        ClaimedResidence region = region(cityId);
        if (region == null) {
            logger.warning("[Residence] La ciudad " + cityId + " no tiene región que cambiar.");
            return false;
        }
        CuboidArea area = area(bounds);
        if (area == null) {
            return false;
        }
        // La región tiene un solo área (la que se creó con ella); se sustituye por la nueva.
        String areaName = region.getAreaMap().keySet().stream().findFirst().orElse("main");
        boolean resized = region.replaceArea(area, areaName);
        if (!resized) {
            logger.warning("[Residence] Residence no cambió la región " + region.getName() + " a " + describe(bounds)
                    + ". ¿Choca con otra región de Residence?");
        }
        return resized;
    }

    @Override
    public boolean deleteRegion(UUID cityId) {
        ResidenceManager manager = manager();
        if (manager == null) {
            return false;
        }
        ClaimedResidence region = manager.getByName(regionName(cityId));
        if (region != null) {
            manager.removeResidence(region);
        }
        // Borrar algo que no existe cuenta como hecho: el resultado es el mismo (no hay región).
        return manager.getByName(regionName(cityId)) == null;
    }

    @Override
    public boolean setProtection(UUID cityId, boolean enabled) {
        ClaimedResidence region = region(cityId);
        if (region == null) {
            return false;
        }
        FlagState state = enabled ? FlagState.FALSE : FlagState.TRUE;
        boolean allSet = true;
        for (String flag : protectionFlags.get()) {
            if (!region.getPermissions().setFlag(flag, state)) {
                logger.warning("[Residence] No se pudo cambiar el flag '" + flag + "' de " + region.getName() + ".");
                allSet = false;
            }
        }
        return allSet;
    }

    @Override
    public boolean hasRegion(UUID cityId) {
        return region(cityId) != null;
    }

    @Override
    public boolean addMember(UUID cityId, UUID playerId) {
        ClaimedResidence region = region(cityId);
        if (region == null) {
            logger.warning("[Residence] La ciudad " + cityId + " no tiene región: no se añadió al jugador "
                    + playerId + ".");
            return false;
        }
        String player = playerName(playerId);
        boolean allSet = true;
        for (String flag : memberFlags.get()) {
            // Residence convierte el nombre del jugador a su UUID por dentro.
            if (!region.getPermissions().setPlayerFlag(player, flag, FlagState.TRUE)) {
                logger.warning("[Residence] No se pudo dar el flag '" + flag + "' a " + player + " en "
                        + region.getName() + ".");
                allSet = false;
            }
        }
        return allSet;
    }

    @Override
    public boolean removeMember(UUID cityId, UUID playerId) {
        ClaimedResidence region = region(cityId);
        if (region == null) {
            return manager() != null; // sin región no hay nada que quitar (si Residence está activo)
        }
        // Quita todos sus flags de jugador en la región: solo CityCore se los da.
        region.getPermissions().removeAllPlayerFlags(playerName(playerId));
        return true;
    }

    /** Nombre del jugador para Residence (sin consultar a internet); si no se conoce, su UUID. */
    private String playerName(UUID playerId) {
        String name = server.getOfflinePlayer(playerId).getName();
        return name != null ? name : playerId.toString();
    }

    private ClaimedResidence region(UUID cityId) {
        ResidenceManager manager = manager();
        return manager == null ? null : manager.getByName(regionName(cityId));
    }

    /** El gestor de regiones de Residence, o null (con aviso) si Residence no está activo. */
    private ResidenceManager manager() {
        Plugin plugin = server.getPluginManager().getPlugin("Residence");
        if (plugin == null || !plugin.isEnabled()) {
            logger.warning("[Residence] Residence no está activo: no se pudo tocar la región.");
            return null;
        }
        return Residence.getInstance().getResidenceManager();
    }

    /** Área de Residence con los límites del rectángulo y toda la altura del mundo, o null si el mundo no existe. */
    private CuboidArea area(RegionBounds bounds) {
        World world = server.getWorld(bounds.world());
        if (world == null) {
            logger.warning("[Residence] El mundo '" + bounds.world() + "' no está cargado.");
            return null;
        }
        Location low = new Location(world, bounds.minX(), world.getMinHeight(), bounds.minZ());
        Location high = new Location(world, bounds.maxX(), world.getMaxHeight() - 1, bounds.maxZ());
        return new CuboidArea(low, high);
    }

    private static String describe(RegionBounds b) {
        return b.world() + " x " + b.minX() + ".." + b.maxX() + ", z " + b.minZ() + ".." + b.maxZ();
    }
}
