package com.mineglicht.citycore.economy.internal;

import java.io.InputStream;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Logger;

import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import com.mineglicht.citycore.cities.api.CityService;
import com.mineglicht.citycore.core.admin.AuditLog;
import com.mineglicht.citycore.core.command.CommandRegistry;
import com.mineglicht.citycore.core.config.ConfigManager;
import com.mineglicht.citycore.core.config.ReloadRegistry;
import com.mineglicht.citycore.core.deletion.CityDataRegistry;
import com.mineglicht.citycore.core.message.MessageService;
import com.mineglicht.citycore.core.module.CityModule;
import com.mineglicht.citycore.core.service.ServiceRegistry;
import com.mineglicht.citycore.core.storage.AsyncSaver;
import com.mineglicht.citycore.core.storage.DatabaseProvider;
import com.mineglicht.citycore.core.storage.MigrationRunner;
import com.mineglicht.citycore.economy.api.EconomyCosts;
import com.mineglicht.citycore.economy.api.EconomyService;
import com.mineglicht.citycore.economy.internal.commands.FundCommand;
import com.mineglicht.citycore.economy.internal.commands.MoneyCommand;
import com.mineglicht.citycore.economy.internal.commands.PremiumCommand;
import com.mineglicht.citycore.economy.internal.commands.TreasuryCommand;
import com.mineglicht.citycore.economy.internal.vault.VaultHook;

/**
 * Módulo de economía (SYS-05).
 *
 * - economy.yml: archivo propio con todo lo que es dinero. Lo lee una instancia
 *   de ConfigManager que solo usa este módulo; los demás piden los precios a
 *   EconomyCosts.
 * - GLICHTCOINS de los jugadores, fondos de las ciudades y tesoro del Estado
 *   (CoinLedger), en memoria desde el arranque. El fondo de las ciudades se
 *   ofrece a los demás módulos como EconomyService (CityFundService).
 * - GLICHTMINES (PremiumLedger): moneda de la tienda web, aparte del tesoro.
 */
public class EconomyModule implements CityModule {

    public static final String ID = "economy";
    static final String FILE_NAME = "economy.yml";

    private final ServiceRegistry services;
    private final Logger logger;
    private final Plugin plugin;
    private final Path dataFolder;
    private final Function<String, InputStream> resources;

    private ConfigManager config;
    private final CoinRepository repository = new CoinRepository();
    // Se crea ya en onLoad para registrar EconomyService; los datos se cargan en onEnable
    // (que corre antes que el de los módulos que dependen de este).
    private final CoinLedger ledger = new CoinLedger(repository);
    // Quita el registro de Vault al apagar (null si Vault no está). Es un Runnable y no un
    // VaultHook para que esta clase no dependa de las clases de Vault.
    private Runnable vaultShutdown;
    // volatile: se cambia entero de una vez al recargar.
    private volatile TreasurySettings treasurySettings;

    public EconomyModule(ServiceRegistry services, Logger logger, Plugin plugin) {
        this(services, logger, plugin, plugin.getDataFolder().toPath(), plugin::getResource);
    }

    /**
     * Para las pruebas de onLoad, que no tienen un Plugin (plugin puede ser null).
     *
     * @param dataFolder carpeta del plugin (donde se crea economy.yml)
     * @param resources  abre un archivo de dentro del .jar por su nombre (Plugin::getResource)
     */
    EconomyModule(ServiceRegistry services, Logger logger, Plugin plugin, Path dataFolder,
                  Function<String, InputStream> resources) {
        this.services = services;
        this.logger = logger;
        this.plugin = plugin;
        this.dataFolder = dataFolder;
        this.resources = resources;
    }

    @Override
    public String getId() {
        return ID;
    }

    /**
     * Las APIs se registran en onLoad para que los módulos que dependen de este
     * las encuentren en su onEnable. economy.yml se lee ya aquí: si tiene un error,
     * el plugin no arranca y la consola dice qué clave falla (igual que con config.yml).
     */
    @Override
    public void onLoad() {
        config = new ConfigManager(dataFolder.resolve(FILE_NAME), () -> resources.apply(FILE_NAME));
        config.load();
        ConfigEconomyCosts costs = new ConfigEconomyCosts(() -> config.getSection(ConfigEconomyCosts.SECTION));
        costs.refresh();
        refreshTreasurySettings();
        // /cc reload: los valores se leen y comprueban de nuevo; si alguno tiene un error, se
        // avisa y se mantienen los anteriores (costes y tesoro se comprueban por separado).
        services.get(ReloadRegistry.class).register(FILE_NAME, () -> {
            config.reload();
            costs.refresh();
            refreshTreasurySettings();
        });
        services.register(EconomyCosts.class, costs);
        services.register(EconomyService.class, new CityFundService(ledger, logger));
    }

    @Override
    public void onEnable() {
        DatabaseProvider database = services.get(DatabaseProvider.class);
        services.get(MigrationRunner.class).migrate(CoinRepository.MODULE_ID, CoinRepository.MIGRATIONS).join();

        // Todo a memoria. Es el único momento en que se espera a la base de datos.
        Map<UUID, Long> balances = database.submit(repository::loadBalances).join();
        Map<UUID, Long> funds = database.submit(repository::loadFunds).join();
        Optional<CoinRepository.Treasury> treasury = database.submit(repository::loadTreasury).join();
        PremiumLedger premium = new PremiumLedger(repository, database, logger);
        premium.load(database.submit(repository::loadPremium).join());
        ledger.load(balances, funds, treasury, treasurySettings.base());
        services.get(AsyncSaver.class).register(ID, ledger);
        services.get(CityDataRegistry.class).register(new EconomyDataParticipant(ledger, logger));

        CoinLedger.Audit audit = ledger.audit();
        if (audit.balanced()) {
            logger.info("Economía: " + balances.size() + " cuentas y " + funds.size() + " fondos de ciudad; tesoro "
                    + audit.treasury() + ", dinero total " + audit.totalIssued() + " (cuadra); " + premium.size()
                    + " saldos de GLICHTMINES.");
        } else {
            logger.severe("Economía: el dinero NO cuadra: tesoro " + audit.treasury() + " + saldos "
                    + audit.balances() + " + fondos " + audit.funds() + " ≠ total emitido " + audit.totalIssued()
                    + ". Revisa la base de datos.");
        }

        MessageService messages = services.get(MessageService.class);
        AccountListener accounts = new AccountListener(ledger, () -> treasurySettings.perNewPlayer(),
                () -> treasurySettings.startingBalance(),
                messages, logger);
        plugin.getServer().getPluginManager().registerEvents(accounts, plugin);
        // Jugadores ya conectados (por ejemplo, tras recargar el plugin): no pasarán por la entrada.
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            accounts.open(player);
        }

        // CityService se pide en cada uso: la economía no depende del módulo de ciudades (sería un círculo).
        Supplier<Optional<CityService>> cities = () -> services.find(CityService.class);
        CommandRegistry commands = services.get(CommandRegistry.class);
        commands.register(new MoneyCommand(ledger, plugin.getServer(), messages));
        commands.register(new FundCommand(ledger, cities, messages, logger));
        commands.register(new TreasuryCommand(ledger, plugin.getServer(), cities, services.get(AuditLog.class),
                messages));
        commands.register(new PremiumCommand(premium, plugin.getServer(), services.get(AuditLog.class), messages));

        // Vault: otros plugins (Residence, tiendas, /pay) usan nuestra moneda.
        if (plugin.getServer().getPluginManager().isPluginEnabled(VaultHook.VAULT_PLUGIN)) {
            vaultShutdown = VaultHook.register(plugin, ledger, () -> treasurySettings.perNewPlayer(),
                    () -> treasurySettings.startingBalance(), messages, logger);
        } else {
            logger.warning("Economía: Vault (VaultUnlocked) no está instalado; los demás plugins no verán"
                    + " los GLICHTCOINS. La economía de CityCore funciona igual.");
        }
    }

    @Override
    public void onDisable() {
        if (vaultShutdown != null) {
            vaultShutdown.run();
            vaultShutdown = null;
        }
        // El último guardado lo hace CityCore (AsyncSaver.shutdown) después de apagar los módulos.
    }

    // ---------- Valores del tesoro (economy.yml) ----------

    /**
     * treasury.base (solo se usa la primera vez que arranca la economía, cuando aún
     * no hay tesoro guardado), treasury.per-new-player y starting-balance.
     */
    private record TreasurySettings(long base, long perNewPlayer, long startingBalance) {
    }

    /** Lee y comprueba los valores del tesoro; si alguno está mal, lanza el error y se mantienen los anteriores. */
    private void refreshTreasurySettings() {
        treasurySettings = new TreasurySettings(nonNegative("treasury.base"),
                nonNegative("treasury.per-new-player"), nonNegative("starting-balance"));
    }

    private long nonNegative(String key) {
        long value = config.getLong(key);
        if (value < 0) {
            throw new IllegalStateException("La clave '" + key + "' de " + FILE_NAME + " debe ser 0 o más.");
        }
        return value;
    }
}
