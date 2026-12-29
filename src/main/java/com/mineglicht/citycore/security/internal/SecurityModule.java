package com.mineglicht.citycore.security.internal;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.logging.Logger;

import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import com.mineglicht.citycore.cities.api.City;
import com.mineglicht.citycore.cities.api.CityService;
import com.mineglicht.citycore.cities.territory.api.TerritoryService;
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
import com.mineglicht.citycore.core.timer.PersistentTimerService;
import com.mineglicht.citycore.economy.api.EconomyCosts;
import com.mineglicht.citycore.economy.api.EconomyService;
import com.mineglicht.citycore.integration.region.CityRegionAdapter;
import com.mineglicht.citycore.integration.residence.CityResidences;
import com.mineglicht.citycore.progression.api.CityLevelService;
import com.mineglicht.citycore.security.api.GolemLevelService;
import com.mineglicht.citycore.security.api.SiegeService;
import com.mineglicht.citycore.security.api.events.SiegeEnded;
import com.mineglicht.citycore.security.internal.commands.GolemCommand;
import com.mineglicht.citycore.security.internal.commands.GolemLevelCommand;
import com.mineglicht.citycore.security.internal.commands.SiegeCommand;
import com.mineglicht.citycore.security.internal.golem.GolemDataParticipant;
import com.mineglicht.citycore.security.internal.golem.GolemFactory;
import com.mineglicht.citycore.security.internal.golem.GolemLevelManager;
import com.mineglicht.citycore.security.internal.golem.GolemLevelRepository;
import com.mineglicht.citycore.security.internal.golem.GolemLevels;
import com.mineglicht.citycore.security.internal.golem.GolemManager;
import com.mineglicht.citycore.security.internal.golem.GolemRepository;
import com.mineglicht.citycore.security.internal.siege.AttackListener;
import com.mineglicht.citycore.security.internal.siege.SiegeManager;

/** Módulo de seguridad (SYS-04): Gólems y su nivel, asedios, vulnerabilidad y recuperación. */
public class SecurityModule implements CityModule {

    public static final String ID = "security";

    /** Duraciones del asedio, en segundos; todas deben ser mayores que 0. */
    static final String[] DURATION_KEYS = {
            "siege.attack-timer",
            "siege.vulnerability",
            "siege.cooldown-defenders-win",
            "siege.cooldown-attackers-win"
    };

    /** La correa y la reposición de Gólems se revisan una vez por segundo (20 ticks). */
    private static final long GOLEM_CHECK_TICKS = 20;

    private final ServiceRegistry services;
    private final Logger logger;
    private final Plugin plugin;
    private final Consumer<Event> events;
    private BukkitTask golemTask;
    /** Al apagar se restaura la protección de las ciudades vulnerables. */
    private VulnerabilityService vulnerability;

    /**
     * @param plugin para registrar los listeners y la tarea de los Gólems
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
        // cities: estado y territorio de la ciudad. region: apagar y restaurar la protección de la ciudad.
        // residence: abrir y restaurar las casas de los jugadores durante el saqueo.
        // economy: cobrar la mejora del Gólem del fondo. progression: nivel máximo del Gólem (paso 9.1).
        return Set.of("cities", "region", "residence", "economy", "progression");
    }

    @Override
    public void onEnable() {
        // Se comprueba ya, para que un error en config.yml se vea al arrancar y no en mitad de un asedio.
        ConfigManager config = services.get(ConfigManager.class);
        for (String key : DURATION_KEYS) {
            duration(config, key);
        }
        GolemFactory.validate(config);
        GolemLevels golemLevels = new GolemLevels(() -> config.getSection("security.golems.levels"));
        golemLevels.validate();
        EconomyCosts costs = services.get(EconomyCosts.class);
        for (int level = 2; level <= golemLevels.maxLevel(); level++) {
            if (costs.golemLevelCost(level).isEmpty()) {
                logger.warning("El nivel " + level + " del Gólem no tiene coste en costs.golem-level de economy.yml: "
                        + "no se puede alcanzar mejorando.");
            }
        }

        // Gólems (paso 5.2). El arranque es el único momento en que se espera a la base de datos.
        MigrationRunner migrations = services.get(MigrationRunner.class);
        DatabaseProvider database = services.get(DatabaseProvider.class);
        GolemRepository repository = new GolemRepository();
        migrations.migrate(GolemRepository.MODULE_ID, GolemRepository.MIGRATIONS).join();
        List<GolemRepository.Row> rows = database.submit(repository::loadAll).join();
        GolemLevelRepository levelRepository = new GolemLevelRepository();
        Map<UUID, Integer> savedLevels = database.submit(levelRepository::loadAll).join();

        CityService cities = services.get(CityService.class);
        var server = plugin.getServer();
        // Nivel del Gólem (paso 9.1): se cobra del fondo y nunca supera lo que permite el nivel de la ciudad.
        EconomyService economy = services.get(EconomyService.class);
        CityLevelService cityLevels = services.get(CityLevelService.class);
        GolemLevelManager levels = new GolemLevelManager(levelRepository, golemLevels, cities,
                cityLevels::getMaxGolemLevel, costs::golemLevelCost, economy, logger);
        levels.load(savedLevels);
        services.register(GolemLevelService.class, levels);

        GolemFactory factory = new GolemFactory(plugin, config, services.get(MessageService.class));
        // Leídos en cada uso: /cc reload los cambia para los Gólems que se creen después
        // (y la vida, también para los que se carguen después).
        GolemManager golems = new GolemManager(repository, factory, cities, server, logger, levels::stats,
                () -> GolemFactory.positive(config, "security.golems.secondary-radius"),
                () -> GolemFactory.positive(config, "security.golems.leash-radius"));
        golems.load(rows);
        levels.setApplier(golems::applyLevel);
        services.get(AsyncSaver.class).register(ID, golems);
        services.get(AsyncSaver.class).register(ID + "-levels", levels);
        server.getPluginManager().registerEvents(golems, plugin);

        // Asedio (paso 5.4): el primer golpe lo empieza, la muerte del principal o el temporizador lo terminan.
        // Después (paso 5.5): vulnerabilidad si ganan los atacantes, y recuperación hasta volver a Activa.
        MessageService messages = services.get(MessageService.class);
        PersistentTimerService timers = services.get(PersistentTimerService.class);
        SiegeManager.Broadcast broadcast = (key, values) -> {
            for (Player player : server.getOnlinePlayers()) {
                messages.send(player, key, values);
            }
            messages.send(server.getConsoleSender(), key, values);
        };
        RecoveryService recovery = new RecoveryService(cities, timers, broadcast, logger,
                // siege.cooldown-attackers-win o siege.cooldown-defenders-win
                result -> duration(config, "siege.cooldown-"
                        + (result == SiegeEnded.Result.ATTACKERS_WIN ? "attackers" : "defenders") + "-win"));
        VulnerabilityService vulnerability = new VulnerabilityService(cities, services.get(CityRegionAdapter.class),
                services.get(CityResidences.class), timers, recovery, broadcast, logger,
                () -> duration(config, "siege.vulnerability"));
        SiegeManager sieges = new SiegeManager(cities, timers, vulnerability, recovery, broadcast, events, logger,
                () -> duration(config, "siege.attack-timer"), golems::healAll);
        services.register(SiegeService.class, sieges);
        golems.setDeathListener(sieges::onGolemDeath);
        golems.setRespawnHold(sieges::holdsRespawn);
        // Cancelaciones (paso 5.6): un administrador pone Inactiva o Bloqueada.
        server.getPluginManager().registerEvents(sieges, plugin);
        this.vulnerability = vulnerability;

        // Eliminación de una ciudad: se cancela lo que tenga en curso y se borran sus Gólems.
        services.get(CityDataRegistry.class).register(new GolemDataParticipant(golems, levels, entityId -> {
            Entity entity = server.getEntity(entityId);
            if (entity != null) {
                entity.remove();
            }
        }, cityId -> sieges.cancel(cityId, SiegeManager.REASON_DELETED, false, false)));

        // Reinicio (paso 5.6): ningún asedio ni vulnerabilidad sobrevive; las ciudades En guerra vuelven a Activa.
        sieges.recoverAfterRestart();

        // Detección del ataque (paso 5.3): los golpes que cuentan van al asedio.
        server.getPluginManager().registerEvents(new AttackListener(golems, cities, sieges, messages,
                sieges::onHit), plugin);
        // PvP bloqueado dentro de una ciudad En recuperación (paso 5.5).
        TerritoryService territories = services.get(TerritoryService.class);
        server.getPluginManager().registerEvents(new PvpBlockListener(cities, territories, messages), plugin);

        // Comandos (paso 5.7): /cc siege y /cc golems. Paso 9.1: /cc golem (temporal hasta el menú).
        CommandRegistry commands = services.get(CommandRegistry.class);
        commands.register(new SiegeCommand(sieges, cities, territories, messages));
        commands.register(new GolemCommand(golems, cities, sieges, services.get(AuditLog.class), messages));
        commands.register(new GolemLevelCommand(levels, cities, economy, server, services.get(AuditLog.class),
                messages));

        // Primero se borran los duplicados ya cargados; después se crean los que falten.
        golems.scanLoaded();
        for (City city : cities.getCities()) {
            golems.ensureGolems(city);
        }
        golemTask = server.getScheduler().runTaskTimer(plugin, golems::tick, GOLEM_CHECK_TICKS, GOLEM_CHECK_TICKS);

        logger.info("Seguridad cargada: " + rows.size() + " Gólems guardados, " + savedLevels.size()
                + " ciudades con el Gólem mejorado.");
    }

    @Override
    public void onDisable() {
        // El último guardado lo hace CityCore (AsyncSaver.shutdown) después de apagar los módulos.
        // Los Gólems se quedan en el mundo: se guardan con su chunk.
        if (golemTask != null) {
            golemTask.cancel();
        }
        // Primera red de seguridad: ninguna región se queda sin protección al apagar (el arranque lo repite).
        if (vulnerability != null) {
            vulnerability.restoreAll();
        }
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
