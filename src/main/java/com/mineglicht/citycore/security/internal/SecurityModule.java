package com.mineglicht.citycore.security.internal;

import java.util.Set;
import java.util.function.Consumer;
import java.util.logging.Logger;

import org.bukkit.event.Event;
import org.bukkit.plugin.Plugin;

import com.mineglicht.citycore.core.config.ConfigManager;
import com.mineglicht.citycore.core.module.CityModule;
import com.mineglicht.citycore.core.service.ServiceRegistry;
import com.mineglicht.citycore.security.api.SiegeService;
import com.mineglicht.citycore.security.internal.siege.SiegeManager;

/** Módulo de seguridad (SYS-04): Gólems, asedios, vulnerabilidad y recuperación. */
public class SecurityModule implements CityModule {

    public static final String ID = "security";

    /** Duraciones del asedio, en segundos; todas deben ser mayores que 0. */
    static final String[] DURATION_KEYS = {
            "siege.attack-timer",
            "siege.vulnerability",
            "siege.cooldown-defenders-win",
            "siege.cooldown-attackers-win"
    };

    private final ServiceRegistry services;
    private final Logger logger;
    // Se usan desde el paso 5.2 (Gólems y listeners) y 5.4 (eventos del asedio).
    @SuppressWarnings("unused")
    private final Plugin plugin;
    @SuppressWarnings("unused")
    private final Consumer<Event> events;

    /**
     * @param plugin para registrar los listeners
     * @param events lanza un evento de Bukkit (PluginManager::callEvent)
     */
    public SecurityModule(ServiceRegistry services, Logger logger, Plugin plugin, Consumer<Event> events) {
        this.services = services;
        this.logger = logger;
        this.plugin = plugin;
        this.events = events;
    }

    @Override
    public String getId() {
        return ID;
    }

    @Override
    public Set<String> getDependencies() {
        // Por id y no por clase: un módulo no importa el internal de otro.
        // cities: estado y territorio de la ciudad. residence: apagar y restaurar la protección.
        return Set.of("cities", "residence");
    }

    @Override
    public void onEnable() {
        // Se comprueba ya, para que un error en config.yml se vea al arrancar y no en mitad de un asedio.
        ConfigManager config = services.get(ConfigManager.class);
        for (String key : DURATION_KEYS) {
            duration(config, key);
        }

        SiegeManager sieges = new SiegeManager();
        services.register(SiegeService.class, sieges);

        logger.info("Seguridad cargada.");
    }

    @Override
    public void onDisable() {
        // Nada que apagar todavía: los asedios llegan en el paso 5.4.
    }

    /** Una duración del asedio en segundos, leída en cada uso (así /cc reload la cambia) y comprobada. */
    static int duration(ConfigManager config, String key) {
        int value = config.getInt(key);
        if (value <= 0) {
            throw new IllegalStateException("La clave '" + key + "' de config.yml debe ser mayor que 0.");
        }
        return value;
    }
}
