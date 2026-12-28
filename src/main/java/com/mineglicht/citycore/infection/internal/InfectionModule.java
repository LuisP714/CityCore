package com.mineglicht.citycore.infection.internal;

import java.util.Set;
import java.util.logging.Logger;

import org.bukkit.plugin.Plugin;

import com.mineglicht.citycore.cities.territory.api.TerritoryService;
import com.mineglicht.citycore.core.command.CommandRegistry;
import com.mineglicht.citycore.core.config.ConfigManager;
import com.mineglicht.citycore.core.config.ReloadRegistry;
import com.mineglicht.citycore.core.message.MessageService;
import com.mineglicht.citycore.core.module.CityModule;
import com.mineglicht.citycore.core.service.ServiceRegistry;
import com.mineglicht.citycore.infection.api.InfectionService;
import com.mineglicht.citycore.infection.internal.commands.InfectionCommand;
import com.mineglicht.citycore.jp.api.JpService;

/**
 * Infección del mundo (paso 11): las apariciones naturales lejos de las ciudades pueden
 * salir infectadas, según la amenaza (distancia a la ciudad, fuerza y grupo del jugador
 * más cercano). Depende de cities (territorios) y jp (JP ganados en total).
 * Sus valores van en su propio archivo, infection.yml (se recarga con /cc reload).
 */
public class InfectionModule implements CityModule {

    public static final String ID = "infection";

    private final ServiceRegistry services;
    private final Logger logger;
    private final Plugin plugin;

    // volatile: /cc reload lo cambia entero de una vez; el listener siempre ve una copia completa.
    private volatile InfectionSettings settings;
    private TierApplier applier;
    private ReinforcementSpawner reinforcements;

    public InfectionModule(ServiceRegistry services, Logger logger, Plugin plugin) {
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
        return Set.of("cities", "jp");
    }

    /** infection.yml se lee ya aquí: si tiene un error, el plugin no arranca y la consola dice qué clave falla. */
    @Override
    public void onLoad() {
        ConfigManager config = new ConfigManager(plugin.getDataFolder().toPath().resolve(InfectionSettings.FILE),
                () -> plugin.getResource(InfectionSettings.FILE));
        config.load();
        settings = read(config);
        services.get(ReloadRegistry.class).register(InfectionSettings.FILE, () -> {
            config.reload();
            settings = read(config); // si falla, se queda la anterior
        });
        applier = new TierApplier(plugin, () -> settings);
        services.register(InfectionService.class, applier);
    }

    private static InfectionSettings read(ConfigManager config) {
        // getRoot: el archivo entero (ConfigManager solo da secciones por su clave).
        return InfectionSettings.read(config.getSection("threat").getRoot(),
                name -> TierApplier.effectType(name) != null);
    }

    @Override
    public void onEnable() {
        InfectionSpawnListener spawns = new InfectionSpawnListener(() -> settings,
                services.get(TerritoryService.class), services.get(JpService.class), applier);
        var pluginManager = plugin.getServer().getPluginManager();
        pluginManager.registerEvents(spawns, plugin);
        // Las recompensas por matar infectados (JP y drops) son de SYS-07 (módulo reward).
        // Refuerzos (11.2): el dado en el primer combate y la vigilancia de los que llegan.
        reinforcements = new ReinforcementSpawner(plugin, () -> settings, services.get(TerritoryService.class),
                applier, new ReinforcementPlanner(System::nanoTime));
        pluginManager.registerEvents(reinforcements, plugin);
        pluginManager.registerEvents(new InfectionCombatListener(applier, reinforcements), plugin);
        // check-every se lee al arrancar: cambiarlo necesita reiniciar.
        long checkEvery = settings.reinforcements().checkEvery();
        plugin.getServer().getScheduler().runTaskTimer(plugin, reinforcements::check, checkEvery, checkEvery);
        services.get(CommandRegistry.class).register(
                new InfectionCommand(() -> settings, spawns, applier, services.get(MessageService.class)));
        logger.info("Infección: " + settings.mobs().size() + " tipos de mob en " + settings.worlds() + ".");
    }

    @Override
    public void onDisable() {
        // Nada que guardar: el tier va en el PDC de cada mob. Los refuerzos no se guardan: se quitan.
        if (reinforcements != null) {
            reinforcements.removeAll();
        }
    }
}
