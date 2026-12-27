package com.mineglicht.citycore.progression.internal;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.function.Supplier;
import java.util.logging.Logger;

import org.bukkit.plugin.Plugin;

import com.mineglicht.citycore.cities.api.CityService;
import com.mineglicht.citycore.citizenship.api.CitizenshipService;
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
import com.mineglicht.citycore.economy.api.EconomyCosts;
import com.mineglicht.citycore.economy.api.EconomyService;
import com.mineglicht.citycore.jp.api.JpService;
import com.mineglicht.citycore.progression.api.CityLevelService;
import com.mineglicht.citycore.progression.internal.commands.LevelCommand;

/**
 * Módulo de progresión (SYS-06): nivel de cada ciudad y subida de nivel.
 *
 * Depende de economy (coste y fondo) y jp (JP ganados en total). El módulo de
 * ciudades depende de este (pide el nivel para el territorio y la expansión), así
 * que CityService y CitizenshipService se piden en cada uso, no como dependencia.
 */
public class ProgressionModule implements CityModule {

    public static final String ID = "progression";

    private final ServiceRegistry services;
    private final Logger logger;
    private final Plugin plugin;
    // cities.levels se lee en cada uso (sirve /cc reload): por eso puede crearse ya, antes de onLoad.
    private final LevelRequirements requirements;
    // Se crea ya para registrar CityLevelService en onLoad; los niveles se cargan en onEnable
    // (que corre antes que el de cities, que depende de este módulo).
    private final CityLevelServiceImpl levels;

    /** @param plugin para el scheduler y los jugadores; puede ser null en las pruebas de onLoad */
    public ProgressionModule(ServiceRegistry services, Logger logger, Plugin plugin) {
        this.services = services;
        this.logger = logger;
        this.plugin = plugin;
        this.requirements = new LevelRequirements(
                () -> services.get(ConfigManager.class).getSection(LevelRequirements.LEVELS_KEY),
                () -> services.get(ConfigManager.class).getInt(LevelRequirements.INACTIVE_KEY));
        this.levels = new CityLevelServiceImpl(new LevelRepository(), requirements);
    }

    @Override
    public String getId() {
        return ID;
    }

    @Override
    public Set<String> getDependencies() {
        return Set.of("economy", "jp");
    }

    /** Se registra en onLoad para que los módulos que dependen de él lo encuentren en su onEnable. */
    @Override
    public void onLoad() {
        services.register(CityLevelService.class, levels);
    }

    @Override
    public void onEnable() {
        requirements.validate(); // un error en config.yml se ve al arrancar
        EconomyCosts costs = services.get(EconomyCosts.class);
        for (int level = 2; level <= requirements.maxLevel(); level++) {
            if (costs.cityLevelCost(level).isEmpty()) {
                logger.warning("Progresión: el nivel " + level + " no tiene coste en costs.city-level de economy.yml;"
                        + " ninguna ciudad podrá subir a él.");
            }
        }

        DatabaseProvider database = services.get(DatabaseProvider.class);
        LevelRepository repository = new LevelRepository();
        services.get(MigrationRunner.class).migrate(LevelRepository.MODULE_ID, LevelRepository.MIGRATIONS).join();
        Map<UUID, Integer> loaded = database.submit(repository::loadAll).join();
        levels.load(loaded);
        services.get(AsyncSaver.class).register(ID, levels);
        services.get(CityDataRegistry.class).register(new ProgressionDataParticipant(levels));

        var server = plugin.getServer();
        Executor mainThread = task -> server.getScheduler().runTask(plugin, task);
        Supplier<Optional<CityService>> cities = () -> services.find(CityService.class);
        Supplier<Optional<CitizenshipService>> citizenship = () -> services.find(CitizenshipService.class);
        LevelUpService levelUp = new LevelUpService(levels, requirements, costs, services.get(EconomyService.class),
                services.get(JpService.class), cities, citizenship,
                id -> server.getPlayer(id) != null,
                // getOfflinePlayer(UUID) no consulta a Mojang; getLastSeen es de Paper (0 si nunca entró).
                id -> server.getOfflinePlayer(id).getLastSeen(),
                System::currentTimeMillis, mainThread, server.getPluginManager()::callEvent, logger);
        services.get(CommandRegistry.class).register(new LevelCommand(levelUp, levels, cities, citizenship, server,
                services.get(AuditLog.class), services.get(MessageService.class), logger));

        logger.info("Progresión: " + loaded.size() + " ciudades con nivel guardado (las demás, en el 1); nivel máximo "
                + requirements.maxLevel() + ".");
    }

    @Override
    public void onDisable() {
        // El último guardado lo hace CityCore (AsyncSaver.shutdown) después de apagar los módulos.
    }
}
