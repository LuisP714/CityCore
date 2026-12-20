package com.mineglicht.citycore.progression.internal;

import java.util.logging.Logger;

import com.mineglicht.citycore.core.module.CityModule;
import com.mineglicht.citycore.core.service.ServiceRegistry;
import com.mineglicht.citycore.progression.api.CityLevelService;

/** Módulo de progresión (SYS-06). En Alpha solo registra el stub. */
public class ProgressionModule implements CityModule {

    public static final String ID = "progression";

    private final ServiceRegistry services;
    private final Logger logger;

    public ProgressionModule(ServiceRegistry services, Logger logger) {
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
        services.register(CityLevelService.class, new StubCityLevelService());
    }

    @Override
    public void onEnable() {
        logger.info("Progresión: usando el stub de Alpha (todas las ciudades en nivel 1).");
    }

    @Override
    public void onDisable() {
    }
}
