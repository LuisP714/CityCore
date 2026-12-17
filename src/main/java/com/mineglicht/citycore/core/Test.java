package com.mineglicht.citycore.core;

import java.util.logging.Logger;

import com.mineglicht.citycore.core.module.CityModule;

/** Módulo de prueba para comprobar en el servidor que el ModuleManager funciona. */
public class Test implements CityModule {

    // Paper avisa si un plugin escribe con System.out; se usa el logger del plugin.
    private final Logger logger;

    public Test(Logger logger) {
        this.logger = logger;
    }

    @Override
    public String getId() {
        return "test";
    }

    @Override
    public void onEnable(){
        logger.info(">>>>TestModule iniciado<<<<");
    }

    @Override
    public void onDisable(){
        logger.info(">>>>TestModule se ha detenido<<<<");
    }
}
