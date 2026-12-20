package com.mineglicht.citycore.economy.internal;

import java.util.logging.Logger;

import com.mineglicht.citycore.core.module.CityModule;
import com.mineglicht.citycore.core.service.ServiceRegistry;
import com.mineglicht.citycore.economy.api.EconomyService;

/** Módulo de economía (SYS-05). En Alpha solo registra el stub. */
public class EconomyModule implements CityModule {

    public static final String ID = "economy";

    private final ServiceRegistry services;
    private final Logger logger;

    public EconomyModule(ServiceRegistry services, Logger logger) {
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
        services.register(EconomyService.class, new StubEconomyService(logger));
    }

    @Override
    public void onEnable() {
        logger.info("Economía: usando el stub de Alpha (los cobros se aceptan sin fondos reales).");
    }

    @Override
    public void onDisable() {
    }
}
