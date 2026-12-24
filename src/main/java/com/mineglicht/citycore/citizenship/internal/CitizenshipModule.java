package com.mineglicht.citycore.citizenship.internal;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.logging.Logger;

import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.plugin.Plugin;

import com.mineglicht.citycore.cities.api.CitizenLookup;
import com.mineglicht.citycore.cities.api.CityService;
import com.mineglicht.citycore.citizenship.api.CitizenshipService;
import com.mineglicht.citycore.citizenship.internal.commands.CitizenCommand;
import com.mineglicht.citycore.core.admin.AuditLog;
import com.mineglicht.citycore.core.command.CommandRegistry;
import com.mineglicht.citycore.core.deletion.CityDataRegistry;
import com.mineglicht.citycore.integration.region.CityRegionAdapter;
import com.mineglicht.citycore.core.config.ConfigManager;
import com.mineglicht.citycore.core.message.MessageService;
import com.mineglicht.citycore.core.module.CityModule;
import com.mineglicht.citycore.core.service.ServiceRegistry;
import com.mineglicht.citycore.core.storage.AsyncSaver;
import com.mineglicht.citycore.core.storage.DatabaseProvider;
import com.mineglicht.citycore.core.storage.MigrationRunner;
import com.mineglicht.citycore.jp.api.JpService;

/** Módulo de ciudadanía (SYS-02). */
public class CitizenshipModule implements CityModule {

    public static final String ID = "citizenship";

    private final ServiceRegistry services;
    private final Logger logger;
    private final Plugin plugin;
    private final Consumer<Event> events;
    /** Restricciones de la fase inicial; al apagar devuelve los permisos quitados. */
    private InitialPhaseManager phase;
    /** GUI de selección; al apagar se cierra a quien la tenga abierta. */
    private CitySelectionGui gui;

    /**
     * @param plugin para registrar los listeners
     * @param events lanza un evento de Bukkit (PluginManager::callEvent)
     */
    public CitizenshipModule(ServiceRegistry services, Logger logger, Plugin plugin, Consumer<Event> events) {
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
        // jp: requisito de JP para entrar (paso 4.3). region: miembros de la región de la ciudad (paso 4.5).
        return Set.of("cities", "jp", "region");
    }

    @Override
    public void onEnable() {
        ConfigManager config = services.get(ConfigManager.class);
        // Se comprueba ya, para que un error en config.yml se vea al arrancar y no al minar.
        maxDepth(config);
        joinRequirement(config);

        // Tablas y datos: el arranque es el único momento en que se espera a la base de datos.
        MigrationRunner migrations = services.get(MigrationRunner.class);
        DatabaseProvider database = services.get(DatabaseProvider.class);
        CitizenshipRepository repository = new CitizenshipRepository();
        migrations.migrate(CitizenshipRepository.MODULE_ID, CitizenshipRepository.MIGRATIONS).join();
        List<CitizenshipRepository.Row> rows = database.submit(repository::loadAll).join();
        List<UUID> unlocked = database.submit(repository::loadUnlocked).join();

        CityService cities = services.get(CityService.class);
        CitizenshipServiceImpl citizenship = new CitizenshipServiceImpl(repository, cities, events);
        citizenship.load(rows, unlocked);

        // Con el mismo objeto: CitizenshipService para quien quiera la API completa y
        // CitizenLookup para SYS-01, que desde ahora ya ve a los ciudadanos.
        services.register(CitizenshipService.class, citizenship);
        services.register(CitizenLookup.class, citizenship);
        services.get(AsyncSaver.class).register(ID, citizenship);

        // Fase inicial (paso 4.2).
        MessageService messages = services.get(MessageService.class);
        var pluginManager = plugin.getServer().getPluginManager();
        phase = new InitialPhaseManager(citizenship, plugin);
        NaturalTerrainHeight terrain = new NaturalTerrainHeight(new NamespacedKey(plugin, "natural-height"));
        pluginManager.registerEvents(new InitialPhaseListener(phase, terrain,
                () -> maxDepth(config), messages, plugin.getServer()), plugin);

        // Ingreso por GUI (paso 4.3).
        JoinRequirementValidator validator = new JoinRequirementValidator(citizenship,
                services.get(JpService.class), () -> joinRequirement(config));
        gui = new CitySelectionGui(cities, citizenship, messages, plugin.getServer());
        CitySelectionListener selection = new CitySelectionListener(gui, validator, messages, plugin);
        pluginManager.registerEvents(selection, plugin);

        // Región y eliminación (paso 4.5): ciudadanos como miembros de la región de su ciudad,
        // y al eliminar una ciudad sus ciudadanos quedan sin ciudad.
        CitizenRegionSync regions = new CitizenRegionSync(services.get(CityRegionAdapter.class), citizenship, logger);
        pluginManager.registerEvents(regions, plugin);
        regions.syncAll();
        services.get(CityDataRegistry.class).register(new CitizenshipDataParticipant(citizenship, cities,
                (playerId, cityName) -> {
                    Player player = plugin.getServer().getPlayer(playerId);
                    if (player != null) {
                        messages.send(player, "citizen.city-deleted", "city", cityName);
                    }
                }));

        // Administración (paso 4.4): /cc citizen.
        services.get(CommandRegistry.class).register(new CitizenCommand(citizenship, cities, gui,
                plugin.getServer(), services.get(AuditLog.class), messages));

        // Jugadores ya conectados (por ejemplo, tras recargar el plugin): no pasarán por PlayerJoinEvent.
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            phase.refreshRegionPermission(player);
            selection.offerLater(player);
        }

        // Ciudadanos de una ciudad que ya no existe (por ejemplo, borrada antes de que la ciudadanía
        // se retirara al eliminar, paso 4.5): solo se avisa; no se cambia nada automáticamente.
        for (UUID cityId : citizenship.getCitiesWithCitizens()) {
            if (cities.getCity(cityId).isEmpty()) {
                logger.warning("Hay " + citizenship.countCitizens(cityId) + " ciudadanos de una ciudad que no existe ("
                        + cityId + ").");
            }
        }

        long citizens = rows.stream().filter(row -> row.cityId() != null).count();
        logger.info("Ciudadanía cargada: " + citizens + " ciudadanos (" + rows.size()
                + " jugadores han tenido ciudad).");
    }

    @Override
    public void onDisable() {
        // El último guardado lo hace CityCore (AsyncSaver.shutdown) después de apagar los módulos.
        if (gui != null) {
            // Si se queda abierta tras apagar el plugin, nadie cancelaría los clics y se podrían sacar los objetos.
            for (Player player : plugin.getServer().getOnlinePlayers()) {
                if (gui.isOpen(player)) {
                    player.closeInventory();
                }
            }
        }
        if (phase != null) {
            phase.releaseAll(plugin.getServer().getOnlinePlayers());
        }
    }

    /** citizenship.join-requirement: JP mínimos para elegir ciudad (no se gastan). */
    private static long joinRequirement(ConfigManager config) {
        int value = config.getInt("citizenship.join-requirement");
        if (value < 0) {
            throw new IllegalStateException("La clave 'citizenship.join-requirement' de config.yml debe ser 0 o más.");
        }
        return value;
    }

    /** citizenship.initial-phase.max-depth, leído en cada uso (así /cc reload lo cambia) y comprobado. */
    private static int maxDepth(ConfigManager config) {
        int value = config.getInt("citizenship.initial-phase.max-depth");
        if (value < 0) {
            throw new IllegalStateException(
                    "La clave 'citizenship.initial-phase.max-depth' de config.yml debe ser 0 o más.");
        }
        return value;
    }
}
