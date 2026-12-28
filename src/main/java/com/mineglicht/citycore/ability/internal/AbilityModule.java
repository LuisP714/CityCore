package com.mineglicht.citycore.ability.internal;

import java.util.List;
import java.util.Set;
import java.util.logging.Logger;

import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;

import com.mineglicht.citycore.ability.api.AbilityService;
import com.mineglicht.citycore.ability.internal.catalog.DecoyAbility;
import com.mineglicht.citycore.ability.internal.catalog.DeflectAbility;
import com.mineglicht.citycore.ability.internal.catalog.FireZoneAbility;
import com.mineglicht.citycore.ability.internal.catalog.FlashAbility;
import com.mineglicht.citycore.ability.internal.catalog.HealAbility;
import com.mineglicht.citycore.ability.internal.catalog.KnockbackAbility;
import com.mineglicht.citycore.ability.internal.catalog.PullAbility;
import com.mineglicht.citycore.ability.internal.catalog.RevealAbility;
import com.mineglicht.citycore.ability.internal.catalog.SeismicWaveAbility;
import com.mineglicht.citycore.ability.internal.catalog.SlownessAbility;
import com.mineglicht.citycore.ability.internal.catalog.SmokeAbility;
import com.mineglicht.citycore.ability.internal.catalog.SummonAbility;
import com.mineglicht.citycore.ability.internal.catalog.TurretAbility;
import com.mineglicht.citycore.ability.internal.catalog.WallAbility;
import com.mineglicht.citycore.ability.internal.commands.AbilityCommand;
import com.mineglicht.citycore.core.command.CommandRegistry;
import com.mineglicht.citycore.core.config.ConfigManager;
import com.mineglicht.citycore.core.config.ReloadRegistry;
import com.mineglicht.citycore.core.message.MessageService;
import com.mineglicht.citycore.core.module.CityModule;
import com.mineglicht.citycore.core.service.ServiceRegistry;
import com.mineglicht.citycore.core.storage.DatabaseProvider;
import com.mineglicht.citycore.core.storage.MigrationRunner;

/**
 * Sistema de habilidades (paso 9.2): habilidades del catálogo que lanzan el Gólem
 * (security/, paso 9.3) y los infectados (infection/, paso 11.4). Solo depende de core.
 * Sus valores van en su propio archivo, abilities.yml (se recarga con /cc reload).
 */
public class AbilityModule implements CityModule {

    public static final String ID = "ability";
    static final String FILE_NAME = "abilities.yml";
    /** Cada cuánto se borran los enfriamientos ya terminados (de mobs muertos, sobre todo). */
    private static final long PRUNE_PERIOD_TICKS = 60 * 20L;

    /** Las habilidades programadas. Cada nueva se añade aquí y en abilities.yml. */
    private final List<CatalogAbility<?>> implemented = List.of(
            new SlownessAbility(),
            new KnockbackAbility(),
            new SmokeAbility(),
            new WallAbility(),
            new SummonAbility(),
            new DeflectAbility(),
            new DecoyAbility(),
            new FlashAbility(),
            new SeismicWaveAbility(),
            new RevealAbility(),
            new FireZoneAbility(),
            new HealAbility(),
            new TurretAbility(),
            new PullAbility());

    private final ServiceRegistry services;
    private final Logger logger;
    private final Plugin plugin;

    private final AbilityCatalog catalog;
    private final Cooldowns cooldowns = new Cooldowns(System::nanoTime);
    private TemporaryBlocks blocks;
    private TemporaryEntities entities;
    private AbilityServiceImpl service;

    public AbilityModule(ServiceRegistry services, Logger logger, Plugin plugin) {
        this.services = services;
        this.logger = logger;
        this.plugin = plugin;
        this.catalog = new AbilityCatalog(implemented, logger);
    }

    @Override
    public String getId() {
        return ID;
    }

    @Override
    public Set<String> getDependencies() {
        return Set.of();
    }

    /** abilities.yml se lee ya aquí: si tiene un error, el plugin no arranca y la consola dice qué clave falla. */
    @Override
    public void onLoad() {
        ConfigManager config = new ConfigManager(plugin.getDataFolder().toPath().resolve(FILE_NAME),
                () -> plugin.getResource(FILE_NAME));
        config.load();
        // getRoot: el archivo entero (ConfigManager solo da secciones por su clave).
        catalog.load(config.getSection("abilities").getRoot());
        services.get(ReloadRegistry.class).register(FILE_NAME, () -> {
            config.reload();
            catalog.load(config.getSection("abilities").getRoot());
        });

        DatabaseProvider database = services.get(DatabaseProvider.class);
        TemporaryBlockRepository repository = new TemporaryBlockRepository();
        blocks = new TemporaryBlocks(plugin, database, repository, logger);
        entities = new TemporaryEntities(plugin);
        service = new AbilityServiceImpl(catalog, cooldowns, new AbilityTools(plugin, blocks, entities), logger);
        services.register(AbilityService.class, service);
    }

    @Override
    public void onEnable() {
        DatabaseProvider database = services.get(DatabaseProvider.class);
        TemporaryBlockRepository repository = new TemporaryBlockRepository();
        services.get(MigrationRunner.class).migrate(TemporaryBlockRepository.MODULE_ID,
                TemporaryBlockRepository.MIGRATIONS).join();
        // Bloques que quedaron puestos si el servidor se cayó a mitad de una habilidad.
        blocks.recover(database.submit(repository::loadAll).join());

        var pluginManager = plugin.getServer().getPluginManager();
        pluginManager.registerEvents(blocks, plugin);
        pluginManager.registerEvents(entities, plugin);
        // Habilidades que escuchan eventos (Desviar: los impactos de proyectiles).
        for (CatalogAbility<?> ability : implemented) {
            if (ability instanceof Listener listener) {
                pluginManager.registerEvents(listener, plugin);
            }
        }
        plugin.getServer().getScheduler().runTaskTimer(plugin, cooldowns::prune, PRUNE_PERIOD_TICKS,
                PRUNE_PERIOD_TICKS);

        services.get(CommandRegistry.class).register(
                new AbilityCommand(service, catalog, services.get(MessageService.class)));
        logger.info("Habilidades: " + catalog.ids().size() + " disponibles " + catalog.ids() + ".");
    }

    @Override
    public void onDisable() {
        // Antes de cerrar la base de datos (CityCore la cierra después de apagar los módulos).
        if (blocks != null) {
            blocks.restoreAll();
        }
        if (entities != null) {
            entities.removeAll();
        }
    }
}
