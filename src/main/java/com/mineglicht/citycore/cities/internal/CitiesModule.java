package com.mineglicht.citycore.cities.internal;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.logging.Logger;

import org.bukkit.event.Event;
import org.bukkit.plugin.Plugin;

import com.mineglicht.citycore.cities.api.City;
import com.mineglicht.citycore.cities.api.CitizenLookup;
import com.mineglicht.citycore.cities.api.CityService;
import com.mineglicht.citycore.cities.internal.commands.BorderCommand;
import com.mineglicht.citycore.cities.internal.commands.CityInfoCommand;
import com.mineglicht.citycore.cities.internal.commands.CityListCommand;
import com.mineglicht.citycore.cities.internal.commands.CreateCityCommand;
import com.mineglicht.citycore.cities.internal.commands.DeleteCityCommand;
import com.mineglicht.citycore.cities.internal.commands.ExpandCommand;
import com.mineglicht.citycore.cities.internal.commands.SetSpawnCommand;
import com.mineglicht.citycore.cities.internal.commands.SetSpecializationCommand;
import com.mineglicht.citycore.cities.internal.commands.SetStateCommand;
import com.mineglicht.citycore.cities.territory.api.Territory;
import com.mineglicht.citycore.cities.territory.api.TerritoryService;
import com.mineglicht.citycore.cities.territory.internal.ExpansionService;
import com.mineglicht.citycore.cities.territory.internal.SizeLimits;
import com.mineglicht.citycore.cities.territory.internal.TerritoryOutline;
import com.mineglicht.citycore.cities.territory.internal.TerritoryRegions;
import com.mineglicht.citycore.cities.territory.internal.TerritoryRepository;
import com.mineglicht.citycore.cities.territory.internal.TerritoryServiceImpl;
import com.mineglicht.citycore.core.admin.AuditLog;
import com.mineglicht.citycore.core.command.CommandRegistry;
import com.mineglicht.citycore.core.config.ConfigManager;
import com.mineglicht.citycore.core.deletion.CityDataRegistry;
import com.mineglicht.citycore.core.message.MessageService;
import com.mineglicht.citycore.core.module.CityModule;
import com.mineglicht.citycore.core.service.ServiceRegistry;
import com.mineglicht.citycore.core.storage.AsyncSaver;
import com.mineglicht.citycore.core.storage.DatabaseProvider;
import com.mineglicht.citycore.core.storage.MigrationRunner;
import com.mineglicht.citycore.economy.api.EconomyService;
import com.mineglicht.citycore.integration.region.CityRegionAdapter;
import com.mineglicht.citycore.integration.residence.CityResidences;
import com.mineglicht.citycore.progression.api.CityLevelService;

/** Módulo de ciudades (SYS-01). */
public class CitiesModule implements CityModule {

    public static final String ID = "cities";

    private static final String SIZE_TABLE = "territory.max-size-per-level";

    private final ServiceRegistry services;
    private final Logger logger;
    private final Plugin plugin;
    private final Executor mainThread;
    private final Consumer<Event> events;
    /** Bordes con partículas en curso; se cancelan al apagar. */
    private TerritoryOutline outline;

    /**
     * @param plugin     para programar tareas repetidas (bordes con partículas)
     * @param mainThread ejecuta una tarea en el hilo principal (scheduler de Bukkit)
     * @param events     lanza un evento de Bukkit (PluginManager::callEvent)
     */
    public CitiesModule(ServiceRegistry services, Logger logger, Plugin plugin, Executor mainThread,
                        Consumer<Event> events) {
        this.services = services;
        this.logger = logger;
        this.plugin = plugin;
        this.mainThread = mainThread;
        this.events = events;
    }

    @Override
    public String getId() {
        return ID;
    }

    @Override
    public Set<String> getDependencies() {
        // Por id y no por clase: un módulo no importa el internal de otro.
        return Set.of("economy", "progression", "region");
    }

    @Override
    public void onEnable() {
        ConfigManager config = services.get(ConfigManager.class);
        // Se comprueban ya, para que un valor erróneo se vea al arrancar y no al usar un comando.
        maxCities(config);
        capacity(config);
        deletionTimeout(config);
        minDistance(config);
        initialWidth(config);
        initialLength(config);
        maxPerCommand(config);
        pricePerBlock(config);
        outlineShowOnChange(config);
        outlineDuration(config);
        outlineSpacing(config);

        // Tablas y datos: el arranque es el único momento en que se espera a la base de datos.
        // Primero cities: territories apunta a ella.
        MigrationRunner migrations = services.get(MigrationRunner.class);
        DatabaseProvider database = services.get(DatabaseProvider.class);
        CityRepository repository = new CityRepository();
        TerritoryRepository territoryRepository = new TerritoryRepository();
        migrations.migrate(CityRepository.MODULE_ID, CityRepository.MIGRATIONS).join();
        migrations.migrate(TerritoryRepository.MODULE_ID, TerritoryRepository.MIGRATIONS).join();
        List<City> loaded = database.submit(repository::loadAll).join();
        List<TerritoryRepository.Row> loadedTerritories = database.submit(territoryRepository::loadAll).join();

        // CityResidences lo registra el módulo residence en su onLoad. No se declara como dependencia
        // porque residence depende de cities (al revés habría un ciclo): se busca en cada uso.
        TerritoryServiceImpl territories = new TerritoryServiceImpl(territoryRepository,
                new SizeLimits(() -> config.getSection(SIZE_TABLE)), () -> minDistance(config),
                () -> initialWidth(config), () -> initialLength(config),
                bounds -> services.find(CityResidences.class).flatMap(residences -> residences.findCut(bounds)));
        territories.load(loadedTerritories);

        CapacityManager capacity = new CapacityManager(() -> capacity(config),
                () -> services.find(CitizenLookup.class));
        CityServiceImpl cities = new CityServiceImpl(repository, capacity, () -> maxCities(config), territories,
                services.get(CityRegionAdapter.class), services.get(CityLevelService.class), events, Instant::now);
        cities.load(loaded);
        services.register(CityService.class, cities);
        services.register(TerritoryService.class, territories);
        // El orden importa: en cada guardado se escribe antes la ciudad que su territorio.
        AsyncSaver saver = services.get(AsyncSaver.class);
        saver.register(ID, cities);
        saver.register(ID + ".territory", territories);

        // Ciudades creadas antes del paso 2.4 no tienen territorio: se avisa.
        // Ciudades sin región de WorldGuard (creadas antes de usar WorldGuard, o borrada a mano
        // en WorldGuard): se les crea ya, con su territorio. El territorio es la fuente de verdad.
        CityRegionAdapter regions = services.get(CityRegionAdapter.class);
        for (City city : loaded) {
            Optional<Territory> territory = territories.getTerritory(city.id());
            if (territory.isEmpty()) {
                logger.warning("La ciudad " + city.name() + " no tiene territorio (se creó antes de que existiera). "
                        + "Elimínala y vuelve a crearla.");
            } else if (!regions.hasRegion(city.id())) {
                if (regions.createRegion(city.id(), TerritoryRegions.toBounds(territory.get()))) {
                    logger.info("Región de WorldGuard creada para la ciudad " + city.name() + ".");
                } else {
                    logger.warning("No se pudo crear la región de WorldGuard de la ciudad " + city.name()
                            + ": su territorio no está protegido.");
                }
            }
        }

        ExpansionService expansion = new ExpansionService(cities, territories,
                services.get(CityLevelService.class), services.get(EconomyService.class),
                services.get(CityRegionAdapter.class), () -> maxPerCommand(config), () -> pricePerBlock(config),
                events, logger);

        CityDeletionCoordinator deletion = new CityDeletionCoordinator(cities,
                services.get(CityDataRegistry.class), mainThread,
                () -> Duration.ofSeconds(deletionTimeout(config)), logger);

        outline = new TerritoryOutline(plugin, () -> outlineShowOnChange(config), () -> outlineDuration(config),
                () -> outlineSpacing(config));

        AuditLog audit = services.get(AuditLog.class);
        MessageService messages = services.get(MessageService.class);
        CommandRegistry commands = services.get(CommandRegistry.class);
        commands.register(new CreateCityCommand(cities, territories, outline, audit, messages));
        commands.register(new DeleteCityCommand(cities, deletion, audit, messages));
        commands.register(new CityInfoCommand(cities, territories, deletion, services.get(CityLevelService.class),
                messages));
        commands.register(new CityListCommand(cities, deletion, messages));
        commands.register(new SetStateCommand(cities, audit, messages));
        commands.register(new SetSpawnCommand(cities, audit, messages));
        commands.register(new SetSpecializationCommand(cities, audit, messages));
        commands.register(new ExpandCommand(cities, territories, expansion, outline, audit, messages));
        commands.register(new BorderCommand(cities, territories, outline, messages));

        long incomplete = loaded.stream().filter(City::pendingDeletion).count();
        logger.info("Ciudades cargadas: " + loaded.size() + "."
                + (incomplete > 0 ? " Con eliminación incompleta: " + incomplete + " (repetir /cc delete)." : ""));
    }

    @Override
    public void onDisable() {
        if (outline != null) {
            outline.stopAll();
        }
    }

    // Valores de config.yml, leídos en cada uso (así /cc reload los cambia) y comprobados.

    private static int maxCities(ConfigManager config) {
        return atLeast(config, "cities.max-cities", 0);
    }

    private static int capacity(ConfigManager config) {
        return atLeast(config, "cities.capacity", 0);
    }

    private static int deletionTimeout(ConfigManager config) {
        return atLeast(config, "cities.deletion-timeout", 1);
    }

    private static int minDistance(ConfigManager config) {
        return atLeast(config, "territory.min-distance", 0);
    }

    private static int initialWidth(ConfigManager config) {
        return atLeast(config, "territory.initial-width", 1);
    }

    private static int initialLength(ConfigManager config) {
        return atLeast(config, "territory.initial-length", 1);
    }

    private static int maxPerCommand(ConfigManager config) {
        return atLeast(config, "expansion.max-per-command", 1);
    }

    private static double pricePerBlock(ConfigManager config) {
        double value = config.getDouble("expansion.price-per-block");
        if (!(value >= 0) || Double.isInfinite(value)) { // !(>= 0) también rechaza NaN
            throw new IllegalStateException("La clave 'expansion.price-per-block' de config.yml debe ser 0 o más.");
        }
        return value;
    }

    private static boolean outlineShowOnChange(ConfigManager config) {
        return config.getBoolean("territory.outline.show-on-change");
    }

    private static int outlineDuration(ConfigManager config) {
        return atLeast(config, "territory.outline.duration", 1);
    }

    private static int outlineSpacing(ConfigManager config) {
        return atLeast(config, "territory.outline.spacing", 1);
    }

    private static int atLeast(ConfigManager config, String key, int min) {
        int value = config.getInt(key);
        if (value < min) {
            throw new IllegalStateException("La clave '" + key + "' de config.yml debe ser al menos " + min + ".");
        }
        return value;
    }
}
