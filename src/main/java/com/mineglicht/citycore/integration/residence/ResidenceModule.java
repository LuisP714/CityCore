package com.mineglicht.citycore.integration.residence;

import java.util.logging.Logger;

import com.mineglicht.citycore.core.deletion.CityDataRegistry;
import com.mineglicht.citycore.core.module.CityModule;
import com.mineglicht.citycore.core.service.ServiceRegistry;

/** Módulo de integración con Residence: registra el ResidenceAdapter. */
public class ResidenceModule implements CityModule {

    public static final String ID = "residence";

    private final ServiceRegistry services;
    private final Logger logger;

    public ResidenceModule(ServiceRegistry services, Logger logger) {
        this.services = services;
        this.logger = logger;
    }

    @Override
    public String getId() {
        return ID;
    }

    /** Se registra en onLoad para que los módulos que dependen de él lo encuentren en su onEnable. */
    @Override
    public void onLoad() {
        // PROVISIONAL: cuando llegue el .jar de Residence 6.0.4.2, aquí se registrará ResidenceAdapterImpl.
        services.register(ResidenceAdapter.class, new PendingResidenceAdapter(logger));
    }

    @Override
    public void onEnable() {
        // Al eliminar una ciudad, su región se borra con los demás datos (coordinador de SYS-01).
        services.get(CityDataRegistry.class)
                .register(new ResidenceDataParticipant(services.get(ResidenceAdapter.class)));
        logger.warning("Residence aún no está integrado: se usa un adaptador provisional. "
                + "Los territorios de las ciudades NO protegen nada en el mundo.");
    }

    @Override
    public void onDisable() {
    }
}
