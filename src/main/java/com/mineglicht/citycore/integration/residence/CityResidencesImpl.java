package com.mineglicht.citycore.integration.residence;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.bukkit.Location;
import org.bukkit.Server;
import org.bukkit.plugin.Plugin;

import com.bekvon.bukkit.residence.Residence;
import com.bekvon.bukkit.residence.containers.Flags;
import com.bekvon.bukkit.residence.protection.ClaimedResidence;
import com.bekvon.bukkit.residence.protection.CuboidArea;
import com.bekvon.bukkit.residence.protection.FlagPermissions.FlagState;
import com.bekvon.bukkit.residence.protection.ResidenceManager;
import com.mineglicht.citycore.core.storage.DatabaseProvider;
import com.mineglicht.citycore.integration.region.RegionBounds;

/**
 * CityResidences con Residence 5.1.4.1. Junto con ResidenceClaimListener, es lo único que
 * importa la API de Residence: si Residence cambia, solo cambian estas clases.
 *
 * Abrir una región = poner en TRUE (abierto a todos) los flags de residence.protection-flags.
 * Antes se guarda cómo estaba cada flag (TRUE, FALSE o sin poner) en memoria y en la tabla
 * residence_flag_backups, y restore lo devuelve tal cual: dueños, miembros y el resto de
 * flags no se tocan nunca.
 *
 * Todo en el hilo principal; la base de datos se escribe en su propio hilo.
 */
public class CityResidencesImpl implements CityResidences {

    /** Prefijo de las regiones de ciudad que CityCore creaba antes en Residence (ahora van en WorldGuard). */
    static final String LEGACY_PREFIX = "citycore-";

    private final Server server;
    private final Supplier<List<String>> protectionFlags;
    private final Function<UUID, Optional<RegionBounds>> territoryOf;
    private final DatabaseProvider database;
    private final ResidenceFlagBackup repository;
    private final Logger logger;

    /** Ciudad abierta → cómo estaban sus flags antes de abrirla. */
    private final Map<UUID, List<ResidenceFlagBackup.Row>> backups = new HashMap<>();

    /**
     * @param protectionFlags residence.protection-flags (se leen en cada uso: cambian con /cc reload)
     * @param territoryOf     territorio de una ciudad (de SYS-01), como rectángulo
     */
    public CityResidencesImpl(Server server, Supplier<List<String>> protectionFlags,
                              Function<UUID, Optional<RegionBounds>> territoryOf, DatabaseProvider database,
                              ResidenceFlagBackup repository, Logger logger) {
        this.server = server;
        this.protectionFlags = protectionFlags;
        this.territoryOf = territoryOf;
        this.database = database;
        this.repository = repository;
        this.logger = logger;
    }

    /** Comprueba ya los flags de config.yml (al arrancar): lanza IllegalStateException si alguno no existe. */
    public void validate() {
        for (String flag : protectionFlags.get()) {
            if (Flags.getFlag(flag) == null) {
                throw new IllegalStateException("'" + flag + "' en 'residence.protection-flags' de config.yml "
                        + "no es un flag de Residence (por ejemplo, build, destroy, use o container).");
            }
        }
    }

    /** Carga las copias guardadas al arrancar (ciudades que quedaron abiertas al apagar el servidor). */
    public void load(Collection<ResidenceFlagBackup.Row> rows) {
        for (ResidenceFlagBackup.Row row : rows) {
            backups.computeIfAbsent(row.cityId(), id -> new ArrayList<>()).add(row);
        }
    }

    /**
     * Borra las regiones de ciudad "citycore-*" que CityCore creaba antes en Residence: ahora la
     * región de la ciudad va en WorldGuard, y esas regiones impedían a los jugadores crear las suyas.
     */
    public void removeLegacyRegions() {
        ResidenceManager manager = manager();
        if (manager == null) {
            return;
        }
        List<ClaimedResidence> legacy = manager.getResidences().values().stream()
                .filter(res -> res.getName().toLowerCase(Locale.ROOT).startsWith(LEGACY_PREFIX))
                .toList();
        for (ClaimedResidence res : legacy) {
            manager.removeResidence(res);
            logger.info("[Residence] Región antigua de ciudad " + res.getName()
                    + " borrada (la ciudad ahora se protege con WorldGuard).");
        }
    }

    @Override
    public Optional<String> findCut(RegionBounds territory) {
        ResidenceManager manager = manager();
        if (manager == null) {
            return Optional.empty();
        }
        for (ClaimedResidence res : manager.getResidences().values()) {
            List<RegionBounds> areas = areas(res);
            boolean touches = areas.stream().anyMatch(territory::intersects);
            boolean inside = areas.stream().allMatch(territory::contains);
            if (touches && !inside) {
                return Optional.of(res.getName());
            }
        }
        return Optional.empty();
    }

    @Override
    public boolean open(UUID cityId) {
        if (backups.containsKey(cityId)) {
            return true; // ya está abierta: no se pisa la copia con los flags ya abiertos
        }
        Optional<RegionBounds> territory = territoryOf.apply(cityId);
        if (territory.isEmpty()) {
            logger.warning("[Residence] La ciudad " + cityId + " no tiene territorio: no se abrieron sus regiones.");
            return false;
        }
        ResidenceManager manager = manager();
        if (manager == null) {
            return false;
        }
        try {
            List<ClaimedResidence> inside = new ArrayList<>();
            for (ClaimedResidence res : manager.getResidences().values()) {
                if (areas(res).stream().anyMatch(territory.get()::intersects)) {
                    collectWithSubzones(res, inside);
                }
            }
            List<ResidenceFlagBackup.Row> rows = new ArrayList<>();
            for (ClaimedResidence res : inside) {
                for (String flag : protectionFlags.get()) {
                    Boolean before = res.getPermissions().getFlags().get(flag);
                    rows.add(new ResidenceFlagBackup.Row(cityId, res.getName(), flag, before));
                    res.getPermissions().setFlag(flag, FlagState.TRUE);
                }
            }
            backups.put(cityId, rows);
            if (!rows.isEmpty()) {
                database.execute(connection -> repository.saveAll(connection, rows))
                        .exceptionally(e -> logError("guardar la copia de los flags de " + cityId, e));
            }
            logger.info("[Residence] " + inside.size() + " regiones de jugadores abiertas en la ciudad " + cityId + ".");
            return true;
        } catch (RuntimeException e) {
            logError("abrir las regiones de la ciudad " + cityId, e);
            return false;
        }
    }

    @Override
    public boolean restore(UUID cityId) {
        List<ResidenceFlagBackup.Row> rows = backups.get(cityId);
        if (rows == null) {
            return true; // no se abrió nada
        }
        ResidenceManager manager = manager();
        if (manager == null) {
            return false; // la copia se queda para restaurar más tarde (por ejemplo, al arrancar)
        }
        try {
            for (ResidenceFlagBackup.Row row : rows) {
                ClaimedResidence res = manager.getByName(row.residence());
                if (res == null) {
                    continue; // su dueño la borró durante el saqueo: no hay nada que restaurar
                }
                FlagState state = row.state() == null ? FlagState.NEITHER
                        : row.state() ? FlagState.TRUE : FlagState.FALSE;
                res.getPermissions().setFlag(row.flag(), state);
            }
        } catch (RuntimeException e) {
            logError("restaurar las regiones de la ciudad " + cityId, e);
            return false;
        }
        backups.remove(cityId);
        database.execute(connection -> repository.deleteCity(connection, cityId))
                .exceptionally(e -> logError("borrar la copia de los flags de " + cityId, e));
        logger.info("[Residence] Regiones de jugadores de la ciudad " + cityId + " restauradas.");
        return true;
    }

    /** Añade la región y todas sus subzonas (y las subzonas de estas). */
    private static void collectWithSubzones(ClaimedResidence res, List<ClaimedResidence> into) {
        into.add(res);
        for (ClaimedResidence sub : res.getSubzones()) {
            collectWithSubzones(sub, into);
        }
    }

    /** Las áreas de una región como rectángulos (una región puede tener varias). */
    static List<RegionBounds> areas(ClaimedResidence res) {
        List<RegionBounds> areas = new ArrayList<>();
        for (CuboidArea area : res.getAreaArray()) {
            areas.add(bounds(area));
        }
        return areas;
    }

    /** Rectángulo X/Z de un área de Residence. */
    static RegionBounds bounds(CuboidArea area) {
        Location low = area.getLowLocation();
        Location high = area.getHighLocation();
        return new RegionBounds(area.getWorldName(), low.getBlockX(), high.getBlockX(),
                low.getBlockZ(), high.getBlockZ());
    }

    /** El gestor de regiones de Residence, o null (con aviso) si Residence no está activo. */
    private ResidenceManager manager() {
        Plugin plugin = server.getPluginManager().getPlugin("Residence");
        if (plugin == null || !plugin.isEnabled()) {
            logger.warning("[Residence] Residence no está activo: no se pudieron tocar las regiones de los jugadores.");
            return null;
        }
        return Residence.getInstance().getResidenceManager();
    }

    private Void logError(String what, Throwable e) {
        logger.log(Level.WARNING, "[Residence] Error al " + what + ".", e);
        return null;
    }
}
