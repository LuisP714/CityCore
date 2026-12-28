package com.mineglicht.citycore.economy.internal.vault;

import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.LongSupplier;
import java.util.logging.Logger;

import org.bukkit.OfflinePlayer;
import org.bukkit.Server;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.ServicesManager;

import com.mineglicht.citycore.core.message.MessageService;
import com.mineglicht.citycore.economy.internal.CoinLedger;

/**
 * Registra CityCore como proveedor de economía en Vault (VaultUnlocked), con las
 * dos APIs: la moderna (vault2) y la antigua (Vault 1). VaultUnlocked no traduce
 * de una a otra, así que se registran las dos y cada plugin encuentra la suya.
 *
 * Solo se llama si el plugin Vault está activo: si no, sus clases no existen en
 * el servidor. Por eso EconomyModule no nombra ninguna clase de este paquete
 * salvo esta, y solo después de comprobarlo.
 */
public final class VaultHook {

    /** Nombre del proveedor que muestran Vault y otros plugins. */
    static final String PROVIDER_NAME = "CityCore";
    /** Nombre del plugin VaultUnlocked (se registra como "Vault" para ser compatible). */
    public static final String VAULT_PLUGIN = "Vault";

    private VaultHook() {
    }

    /**
     * Prioridad máxima: si otro plugin también ofrece una economía (por ejemplo
     * EssentialsX), Vault entrega la nuestra.
     *
     * @return cómo quitar el registro al apagar el módulo
     */
    public static Runnable register(Plugin plugin, CoinLedger ledger, LongSupplier perNewPlayer,
                                    LongSupplier startingBalance, MessageService messages, Logger logger) {
        Server server = plugin.getServer();
        VaultCoins coins = new VaultCoins(ledger, perNewPlayer, startingBalance,
                id -> isRealPlayer(server, id), logger);
        VaultText text = new VaultText(messages);

        LegacyVaultEconomy legacy = new LegacyVaultEconomy(coins, text, name -> accountOf(server, name));
        ModernVaultEconomy modern = new ModernVaultEconomy(coins, text, id -> nameOf(server, id),
                ledger::accountIds, ids -> namesOf(server, ids));

        ServicesManager services = server.getServicesManager();
        services.register(net.milkbowl.vault.economy.Economy.class, legacy, plugin, ServicePriority.Highest);
        services.register(net.milkbowl.vault2.economy.Economy.class, modern, plugin, ServicePriority.Highest);
        logger.info("Economía: registrada en Vault (APIs moderna y antigua) como proveedor de GLICHTCOINS.");

        return () -> {
            legacy.disable();
            modern.disable();
            services.unregister(net.milkbowl.vault.economy.Economy.class, legacy);
            services.unregister(net.milkbowl.vault2.economy.Economy.class, modern);
        };
    }

    /** Un jugador que ha entrado alguna vez (getOfflinePlayer(UUID) no consulta a Mojang). */
    private static boolean isRealPlayer(Server server, UUID id) {
        return server.getPlayer(id) != null || server.getOfflinePlayer(id).hasPlayedBefore();
    }

    /**
     * Cuenta de un nombre (API antigua): la del jugador con ese nombre si ha
     * entrado alguna vez; si no, una cuenta propia de ese nombre (otros plugins
     * crean cuentas con nombres que no son jugadores, como la de un pueblo).
     * Nunca consulta a Mojang: getOfflinePlayer(nombre) podría bloquear el servidor.
     */
    static UUID accountOf(Server server, String name) {
        Player online = server.getPlayerExact(name);
        if (online != null) {
            return online.getUniqueId();
        }
        OfflinePlayer cached = server.getOfflinePlayerIfCached(name);
        if (cached != null && cached.hasPlayedBefore()) {
            return cached.getUniqueId();
        }
        return UUID.nameUUIDFromBytes(("CityCore:" + name).getBytes(StandardCharsets.UTF_8));
    }

    private static Optional<String> nameOf(Server server, UUID id) {
        return Optional.ofNullable(server.getOfflinePlayer(id).getName());
    }

    private static Map<UUID, String> namesOf(Server server, Collection<UUID> ids) {
        Map<UUID, String> result = new LinkedHashMap<>();
        for (UUID id : ids) {
            nameOf(server, id).ifPresent(name -> result.put(id, name));
        }
        return result;
    }
}
