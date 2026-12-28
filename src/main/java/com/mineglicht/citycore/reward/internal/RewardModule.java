package com.mineglicht.citycore.reward.internal;

import java.util.Set;
import java.util.logging.Logger;

import org.bukkit.Material;
import org.bukkit.plugin.Plugin;

import com.mineglicht.citycore.core.config.ConfigManager;
import com.mineglicht.citycore.core.config.ReloadRegistry;
import com.mineglicht.citycore.core.message.MessageService;
import com.mineglicht.citycore.core.module.CityModule;
import com.mineglicht.citycore.core.service.ServiceRegistry;
import com.mineglicht.citycore.infection.api.InfectionService;
import com.mineglicht.citycore.jp.api.JpEarningService;
import com.mineglicht.citycore.jp.api.JpService;

/**
 * SYS-07 Recompensas: decide qué se gana por cada logro del juego y se lo pide al sistema
 * que lo administra (los JP a SYS-03). Los demás sistemas no reparten recompensas: solo
 * dicen qué pasó. Por ahora, matar infectados (paso 11); más adelante, asedios y misiones.
 * Sus valores van en su propio archivo, rewards.yml (se recarga con /cc reload).
 */
public class RewardModule implements CityModule {

    public static final String ID = "reward";

    private final ServiceRegistry services;
    private final Logger logger;
    private final Plugin plugin;

    // volatile: /cc reload lo cambia entero de una vez; los listeners siempre ven una copia completa.
    private volatile RewardSettings settings;

    public RewardModule(ServiceRegistry services, Logger logger, Plugin plugin) {
        this.services = services;
        this.logger = logger;
        this.plugin = plugin;
    }

    @Override
    public String getId() {
        return ID;
    }

    @Override
    public Set<String> getDependencies() {
        return Set.of("jp", "infection");
    }

    /** rewards.yml se lee ya aquí: si tiene un error, el plugin no arranca y la consola dice qué clave falla. */
    @Override
    public void onLoad() {
        ConfigManager config = new ConfigManager(plugin.getDataFolder().toPath().resolve(RewardSettings.FILE),
                () -> plugin.getResource(RewardSettings.FILE));
        config.load();
        settings = read(config);
        services.get(ReloadRegistry.class).register(RewardSettings.FILE, () -> {
            config.reload();
            settings = read(config); // si falla, se queda la anterior
        });
    }

    private RewardSettings read(ConfigManager config) {
        // getRoot: el archivo entero (ConfigManager solo da secciones por su clave).
        RewardSettings read = RewardSettings.read(config.getSection("infection").getRoot(), RewardModule::itemExists);
        if (read.infection().skippedCustom() > 0) {
            logger.warning("Recompensas: " + read.infection().skippedCustom() + " drops de ítems personalizados"
                    + " (custom:) se saltan hasta que existan los ítems de items.yml (paso 8.1).");
        }
        return read;
    }

    /** Ítem de Minecraft por su nombre ("diamond"). */
    private static boolean itemExists(String name) {
        Material material = Material.matchMaterial(name);
        return material != null && material.isItem() && !material.isAir();
    }

    @Override
    public void onEnable() {
        plugin.getServer().getPluginManager().registerEvents(new InfectionRewardListener(() -> settings,
                services.get(InfectionService.class), services.get(JpEarningService.class),
                services.get(JpService.class), services.get(MessageService.class)), plugin);
        logger.info("Recompensas: listas (infección).");
    }

    @Override
    public void onDisable() {
        // Nada que guardar: los JP los guarda SYS-03.
    }
}
