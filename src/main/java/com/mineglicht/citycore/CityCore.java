package com.mineglicht.citycore;

import org.bukkit.plugin.java.JavaPlugin;

import com.mineglicht.citycore.core.ModuleManager;
import com.mineglicht.citycore.core.Test;

public final class CityCore extends JavaPlugin {
    private ModuleManager moduleManager;

    @Override
    public void onEnable() {
        getLogger().info("Iniciando CityCore...");

        moduleManager=new ModuleManager(); //CREAR EL ADMINISTRADOR DE MODULOS

        //>>>> REGISTRA LOS MODULOS <<<<
        moduleManager.registerModule(new Test());
        //         >>>>><<<<

        moduleManager.enableModules(); //INICIALIZAR LOS MODULOS REGISTRADOS

        getLogger().info("CityCore se ha inicializado correctamente.");
    }

    @Override
    public void onDisable() {
        getLogger().info("Deteniendo CityCore...");

        if(moduleManager != null){
            moduleManager.disableModules();
        }
        
        getLogger().info("CITYCORE se ha detenido.");
    }

    public ModuleManager getModuleManager(){
        return moduleManager;
    }
}
