package com.mineglicht.citycore.integration.region;

import java.util.List;
import java.util.logging.Logger;

import org.bukkit.Server;

import com.mineglicht.citycore.core.config.ConfigManager;
import com.mineglicht.citycore.core.deletion.CityDataRegistry;
import com.mineglicht.citycore.core.module.CityModule;
import com.mineglicht.citycore.core.service.ServiceRegistry;

/**
 * Módulo de la región de cada ciudad: registra el CityRegionAdapter.
 *
 * Si el plugin WorldGuard está instalado se usa el adaptador real (WorldGuardRegionAdapter).
 * Si no, el de respaldo (PendingRegionAdapter): el plugin funciona, pero los territorios
 * no protegen nada, y se avisa en la consola.
 */
public class RegionModule implements CityModule {

    public static final String ID = "region";

    private final ServiceRegistry services;
    private final Logger logger;
    private final Server server;

    private WorldGuardRegionAdapter real;

    /** @param server para saber si WorldGuard está instalado y llegar a sus mundos */
    public RegionModule(ServiceRegistry services, Logger logger, Server server) {
        this.services = services;
        this.logger = logger;
        this.server = server;
    }

    @Override
    public String getId() {
        return ID;
    }

    /** Se registra en onLoad para que los módulos que dependen de él lo encuentren en su onEnable. */
    @Override
    public void onLoad() {
        // softdepend en plugin.yml: si WorldGuard está instalado, se carga y se activa antes que CITYCORE.
        if (server.getPluginManager().getPlugin("WorldGuard") != null) {
            ConfigManager config = services.get(ConfigManager.class);
            real = new WorldGuardRegionAdapter(server, () -> openFlags(config), logger);
            services.register(CityRegionAdapter.class, real);
        } else {
            services.register(CityRegionAdapter.class, new PendingRegionAdapter(logger));
        }
    }

    @Override
    public void onEnable() {
        if (real != null) {
            real.validate(); // un flag mal escrito en config.yml se ve al arrancar, no en un asedio
            logger.info("WorldGuard integrado: cada ciudad tiene su región de WorldGuard.");
        } else {
            logger.warning("WorldGuard no está instalado: se usa un adaptador de respaldo. "
                    + "Los territorios de las ciudades NO protegen nada en el mundo.");
        }
        // Al eliminar una ciudad, su región se borra con los demás datos (coordinador de SYS-01).
        services.get(CityDataRegistry.class)
                .register(new RegionDataParticipant(services.get(CityRegionAdapter.class)));
    }

    @Override
    public void onDisable() {
    }

    /** region.siege-open-flags, leído en cada uso (cambia con /cc reload). */
    private static List<String> openFlags(ConfigManager config) {
        return config.getSection("region").getStringList("siege-open-flags");
    }
}
