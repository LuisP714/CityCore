package com.mineglicht.citycore.integration.residence;

import java.util.List;
import java.util.logging.Logger;

import org.bukkit.Server;

import com.mineglicht.citycore.core.config.ConfigManager;
import com.mineglicht.citycore.core.deletion.CityDataRegistry;
import com.mineglicht.citycore.core.module.CityModule;
import com.mineglicht.citycore.core.service.ServiceRegistry;

/**
 * Módulo de integración con Residence: registra el ResidenceAdapter.
 *
 * Si el plugin Residence está instalado se usa el adaptador real (ResidenceAdapterImpl).
 * Si no, el provisional (PendingResidenceAdapter): el plugin funciona, pero los
 * territorios no protegen nada, y se avisa en la consola.
 */
public class ResidenceModule implements CityModule {

    public static final String ID = "residence";

    private final ServiceRegistry services;
    private final Logger logger;
    private final Server server;

    private ResidenceAdapterImpl real;

    /** @param server para saber si Residence está instalado y llegar a sus mundos */
    public ResidenceModule(ServiceRegistry services, Logger logger, Server server) {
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
        // softdepend en plugin.yml: si Residence está instalado, se carga y se activa antes que CITYCORE.
        if (server.getPluginManager().getPlugin("Residence") != null) {
            ConfigManager config = services.get(ConfigManager.class);
            real = new ResidenceAdapterImpl(server, () -> protectionFlags(config), () -> memberFlags(config), logger);
            services.register(ResidenceAdapter.class, real);
        } else {
            services.register(ResidenceAdapter.class, new PendingResidenceAdapter(logger));
        }
    }

    @Override
    public void onEnable() {
        if (real != null) {
            real.validate(); // un flag mal escrito en config.yml se ve al arrancar, no en un asedio
            logger.info("Residence integrado: cada ciudad tiene su región de Residence.");
        } else {
            logger.warning("Residence no está instalado: se usa un adaptador provisional. "
                    + "Los territorios de las ciudades NO protegen nada en el mundo.");
        }
        // Al eliminar una ciudad, su región se borra con los demás datos (coordinador de SYS-01).
        services.get(CityDataRegistry.class)
                .register(new ResidenceDataParticipant(services.get(ResidenceAdapter.class)));
    }

    @Override
    public void onDisable() {
    }

    /** residence.protection-flags, leído en cada uso (cambia con /cc reload). */
    private static List<String> protectionFlags(ConfigManager config) {
        return config.getSection("residence").getStringList("protection-flags");
    }

    /** residence.member-flags, leído en cada uso (cambia con /cc reload). */
    private static List<String> memberFlags(ConfigManager config) {
        return config.getSection("residence").getStringList("member-flags");
    }
}
