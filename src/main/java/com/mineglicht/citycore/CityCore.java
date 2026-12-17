package com.mineglicht.citycore;

import java.util.logging.Level;

import org.bukkit.plugin.java.JavaPlugin;

import com.mineglicht.citycore.core.Test;
import com.mineglicht.citycore.core.module.ModuleManager;

public final class CityCore extends JavaPlugin {
    private ModuleManager moduleManager;

    @Override
    public void onEnable() {
        getLogger().info("Iniciando CityCore...");

        moduleManager=new ModuleManager(getLogger()); //CREAR EL ADMINISTRADOR DE MODULOS

        try {
            //>>>> REGISTRA LOS MODULOS <<<<
            moduleManager.registerModule(new Test(getLogger()));
            //         >>>>><<<<

            moduleManager.enableModules(); //INICIALIZAR LOS MODULOS REGISTRADOS
        } catch (RuntimeException e) {
            // Falta una dependencia, hay un ciclo o un módulo falló al iniciar:
            // mostramos el motivo y desactivamos el plugin en vez de dejarlo a medias.
            getLogger().log(Level.SEVERE, "No se pudo iniciar CityCore: " + e.getMessage(), e);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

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
