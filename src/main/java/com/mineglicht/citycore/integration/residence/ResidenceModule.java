package com.mineglicht.citycore.integration.residence;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;

import org.bukkit.plugin.Plugin;

import com.mineglicht.citycore.cities.api.CityService;
import com.mineglicht.citycore.cities.territory.api.Territory;
import com.mineglicht.citycore.cities.territory.api.TerritoryService;
import com.mineglicht.citycore.core.config.ConfigManager;
import com.mineglicht.citycore.core.message.MessageService;
import com.mineglicht.citycore.core.module.CityModule;
import com.mineglicht.citycore.core.service.ServiceRegistry;
import com.mineglicht.citycore.core.storage.DatabaseProvider;
import com.mineglicht.citycore.core.storage.MigrationRunner;
import com.mineglicht.citycore.integration.region.RegionBounds;

/**
 * Módulo de integración con Residence: las regiones de los jugadores dentro de las ciudades.
 * La región de la ciudad en sí va en WorldGuard (módulo region); Residence queda libre para
 * que los jugadores creen sus casas, subzonas y alquileres.
 *
 * - Registra CityResidences en onLoad (así SYS-01 puede usarlo para comprobar que un territorio
 *   no corta una región de Residence, aunque se activa antes que este módulo).
 * - Al activarse: carga la copia de flags de un saqueo que quedó a medias, borra las regiones
 *   "citycore-*" antiguas y registra ResidenceClaimListener.
 *
 * Depende de cities: el listener necesita saber qué ciudad hay en cada sitio y la del jugador.
 * Si Residence no está instalado se registra CityResidences.NONE y no hace nada más.
 */
public class ResidenceModule implements CityModule {

    public static final String ID = "residence";

    private final ServiceRegistry services;
    private final Logger logger;
    private final Plugin plugin;

    private CityResidencesImpl real;

    /** @param plugin para saber si Residence está instalado y registrar el listener */
    public ResidenceModule(ServiceRegistry services, Logger logger, Plugin plugin) {
        this.services = services;
        this.logger = logger;
        this.plugin = plugin;
    }

    @Override
    public String getId() {
        return ID;
    }

    @Override
    public Set<String> getDependencies() {
        // Por id y no por clase: un módulo no importa el internal de otro.
        return Set.of("cities");
    }

    @Override
    public void onLoad() {
        // softdepend en plugin.yml: si Residence está instalado, se carga y se activa antes que CITYCORE.
        if (plugin.getServer().getPluginManager().getPlugin("Residence") != null) {
            ConfigManager config = services.get(ConfigManager.class);
            real = new CityResidencesImpl(plugin.getServer(), () -> protectionFlags(config), this::territoryOf,
                    services.get(DatabaseProvider.class), new ResidenceFlagBackup(), logger);
            services.register(CityResidences.class, real);
        } else {
            services.register(CityResidences.class, CityResidences.NONE);
        }
    }

    @Override
    public void onEnable() {
        if (real == null) {
            logger.warning("Residence no está instalado: los jugadores no pueden proteger sus casas.");
            return;
        }
        real.validate(); // un flag mal escrito en config.yml se ve al arrancar, no en un asedio

        // El arranque es el único momento en que se espera a la base de datos.
        ResidenceFlagBackup repository = new ResidenceFlagBackup();
        services.get(MigrationRunner.class).migrate(ResidenceFlagBackup.MODULE_ID, ResidenceFlagBackup.MIGRATIONS)
                .join();
        real.load(services.get(DatabaseProvider.class).submit(repository::loadAll).join());

        real.removeLegacyRegions();

        TerritoryService territories = services.get(TerritoryService.class);
        plugin.getServer().getPluginManager().registerEvents(new ResidenceClaimListener(territories::getCityAt,
                services.get(CityService.class), services.get(MessageService.class)), plugin);
        logger.info("Residence integrado: los ciudadanos pueden crear regiones solo dentro de su ciudad.");
    }

    @Override
    public void onDisable() {
    }

    /** Territorio de una ciudad como rectángulo; se consulta en cada uso (SYS-01 se activa antes). */
    private Optional<RegionBounds> territoryOf(UUID cityId) {
        return services.get(TerritoryService.class).getTerritory(cityId).map(ResidenceModule::toBounds);
    }

    private static RegionBounds toBounds(Territory t) {
        return new RegionBounds(t.world(), t.minX(), t.maxX(), t.minZ(), t.maxZ());
    }

    /** residence.protection-flags, leído en cada uso (cambia con /cc reload). */
    private static List<String> protectionFlags(ConfigManager config) {
        return config.getSection("residence").getStringList("protection-flags");
    }
}
