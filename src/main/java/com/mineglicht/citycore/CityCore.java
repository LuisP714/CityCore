package com.mineglicht.citycore;

import java.util.logging.Level;

import org.bukkit.plugin.java.JavaPlugin;

import com.mineglicht.citycore.core.Test;
import com.mineglicht.citycore.core.config.ConfigManager;
import com.mineglicht.citycore.core.module.ModuleManager;
import com.mineglicht.citycore.core.service.ServiceRegistry;

public final class CityCore extends JavaPlugin {
    private ModuleManager moduleManager;
    private ServiceRegistry services;

    @Override
    public void onEnable() {
        getLogger().info("Iniciando CityCore...");

        services = new ServiceRegistry(); //REGISTRO DE SERVICIOS: se pasa a los módulos que lo necesiten
        moduleManager=new ModuleManager(getLogger()); //CREAR EL ADMINISTRADOR DE MODULOS

        try {
            // Configuración antes que los módulos: los módulos leen sus valores en onLoad/onEnable.
            // Se usa ConfigManager y no getConfig() de Bukkit, para tener errores claros.
            ConfigManager config = new ConfigManager(
                    getDataFolder().toPath().resolve("config.yml"),
                    () -> getResource("config.yml"));
            config.load();
            services.register(ConfigManager.class, config);
            getLogger().info("Configuración cargada (config.yml).");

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
        if (services != null) {
            // Después de apagar los módulos: mientras se apagan aún pueden usar servicios.
            services.clear();
        }

        getLogger().info("CITYCORE se ha detenido.");
    }

    public ModuleManager getModuleManager(){
        return moduleManager;
    }
}
