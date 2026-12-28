package com.mineglicht.citycore.jp.internal;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.logging.Logger;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.plugin.Plugin;

import com.mineglicht.citycore.core.admin.AuditLog;
import com.mineglicht.citycore.core.command.CommandRegistry;
import com.mineglicht.citycore.core.config.ConfigManager;
import com.mineglicht.citycore.core.message.MessageService;
import com.mineglicht.citycore.core.module.CityModule;
import com.mineglicht.citycore.core.service.ServiceRegistry;
import com.mineglicht.citycore.core.storage.AsyncSaver;
import com.mineglicht.citycore.core.storage.DatabaseProvider;
import com.mineglicht.citycore.core.storage.MigrationRunner;
import com.mineglicht.citycore.infection.api.InfectionService;
import com.mineglicht.citycore.jp.api.JpEarningService;
import com.mineglicht.citycore.jp.api.JpService;
import com.mineglicht.citycore.jp.internal.commands.JpCommand;
import com.mineglicht.citycore.jp.internal.listeners.JpLoadListener;
import com.mineglicht.citycore.jp.internal.listeners.CraftListener;
import com.mineglicht.citycore.jp.internal.listeners.DistanceTracker;
import com.mineglicht.citycore.jp.internal.listeners.EarningListener;
import com.mineglicht.citycore.jp.internal.listeners.EquipListener;
import com.mineglicht.citycore.jp.internal.listeners.MiningListener;
import com.mineglicht.citycore.jp.internal.listeners.UseListener;

/** Módulo de JP (SYS-03). Solo depende de core. */
public class JpModule implements CityModule {

    public static final String ID = "jp";
    /** Minecraft hace 20 ticks por segundo (no es un valor de juego, es el reloj del servidor). */
    private static final long TICKS_PER_SECOND = 20;

    private final ServiceRegistry services;
    private final Logger logger;
    private final Plugin plugin;
    private final Consumer<Event> events;

    /**
     * @param plugin para registrar los listeners y ejecutar en el hilo principal
     * @param events lanza un evento de Bukkit (PluginManager::callEvent)
     */
    public JpModule(ServiceRegistry services, Logger logger, Plugin plugin, Consumer<Event> events) {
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
    public void onEnable() {
        ConfigManager config = services.get(ConfigManager.class);
        // Se comprueban ya, para que un error en config.yml se vea al arrancar y no al minar.
        noticeCooldown(config);
        RequirementService requirements = new RequirementService(() -> config.getSection("jp.mining"),
                () -> config.getSection("jp.items"), JpModule::blockName, JpModule::itemName, logger);
        requirements.validate();

        MigrationRunner migrations = services.get(MigrationRunner.class);
        DatabaseProvider database = services.get(DatabaseProvider.class);
        JpRepository repository = new JpRepository();
        migrations.migrate(JpRepository.MODULE_ID, JpRepository.MIGRATIONS).join();

        JpServiceImpl jp = new JpServiceImpl(repository, events,
                ids -> database.submit(c -> repository.loadMany(c, ids)));
        JpEarningEngine earning = new JpEarningEngine(jp, () -> config.getSection("jp.earning"),
                JpModule::blockName, () -> ThreadLocalRandom.current().nextDouble(), System::nanoTime, logger);
        earning.validate(); // antes de registrar nada: un error en config.yml no deja el módulo a medias
        // Jugadores ya conectados (por ejemplo, tras recargar el plugin): se cargan ya,
        // porque no pasarán por la pre-conexión. El arranque es el único momento en que se espera.
        List<UUID> online = plugin.getServer().getOnlinePlayers().stream().map(Player::getUniqueId).toList();
        if (!online.isEmpty()) {
            Map<UUID, JpRepository.Row> loaded = database.submit(c -> repository.loadMany(c, online)).join();
            loaded.values().forEach(jp::putLoaded);
        }
        services.register(JpService.class, jp);
        services.register(JpEarningService.class, earning); // para SYS-07 Recompensas (JP con enfriamiento)
        services.get(AsyncSaver.class).register(ID, jp);

        MessageService messages = services.get(MessageService.class);
        plugin.getServer().getPluginManager().registerEvents(
                new JpLoadListener(jp, repository, database, messages, logger), plugin);
        NoticeLimiter notices = new NoticeLimiter(() -> noticeCooldown(config), System::nanoTime);
        // Un solo NoticeLimiter para todos: un aviso cada pocos segundos aunque se bloqueen varias cosas a la vez.
        var pluginManager = plugin.getServer().getPluginManager();
        pluginManager.registerEvents(new MiningListener(jp, requirements, notices, messages, logger), plugin);
        pluginManager.registerEvents(new CraftListener(jp, requirements, notices, messages, logger), plugin);
        pluginManager.registerEvents(new EquipListener(jp, requirements, notices, messages), plugin);
        pluginManager.registerEvents(new UseListener(jp, requirements, notices, messages), plugin);

        // Obtención (paso 3.4). Después de MiningListener: en la misma prioridad Bukkit respeta el
        // orden de registro, así el "+JP" de la barra de acción queda encima del "-JP" del cobro.
        AntiExploitService antiExploit = new AntiExploitService(new NamespacedKey(plugin, "placed-ores"));
        pluginManager.registerEvents(new EarningListener(earning, antiExploit, jp, messages,
                () -> services.find(InfectionService.class)), plugin);
        DistanceTracker distance = new DistanceTracker(earning, jp, messages, plugin.getServer());
        pluginManager.registerEvents(distance, plugin);
        plugin.getServer().getScheduler().runTaskTimer(plugin, distance, TICKS_PER_SECOND, TICKS_PER_SECOND);

        Executor mainThread = task -> plugin.getServer().getScheduler().runTask(plugin, task);
        services.get(CommandRegistry.class).register(new JpCommand(jp, repository, database, plugin.getServer(),
                mainThread, services.get(AuditLog.class), messages, logger));
        logger.info("JP: saldos listos (se cargan al conectarse cada jugador).");
    }

    @Override
    public void onDisable() {
        // El último guardado lo hace CityCore (AsyncSaver.shutdown) después de apagar los módulos.
    }

    /** Nombre canónico de un bloque ("iron_ore" → "IRON_ORE"), o vacío si no existe o no es un bloque. */
    private static Optional<String> blockName(String name) {
        Material material = Material.matchMaterial(name);
        return material != null && material.isBlock() ? Optional.of(material.name()) : Optional.empty();
    }

    /** Nombre canónico de un objeto ("diamond_pickaxe" → "DIAMOND_PICKAXE"), o vacío si no existe o no es un objeto. */
    private static Optional<String> itemName(String name) {
        Material material = Material.matchMaterial(name);
        return material != null && material.isItem() ? Optional.of(material.name()) : Optional.empty();
    }

    /** jp.notice-cooldown, leído en cada uso (cambia con /cc reload). */
    private static int noticeCooldown(ConfigManager config) {
        int value = config.getInt("jp.notice-cooldown");
        if (value < 0) {
            throw new IllegalStateException("La clave 'jp.notice-cooldown' de config.yml debe ser 0 o más.");
        }
        return value;
    }
}
