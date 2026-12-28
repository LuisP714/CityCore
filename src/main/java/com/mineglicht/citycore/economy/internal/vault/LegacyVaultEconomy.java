package com.mineglicht.citycore.economy.internal.vault;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

import org.bukkit.OfflinePlayer;

import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import net.milkbowl.vault.economy.EconomyResponse.ResponseType;

/**
 * Adaptador de la API antigua de Vault 1 (net.milkbowl.vault.economy.Economy),
 * la que siguen usando Residence y muchas tiendas. Toda la lógica está en VaultCoins.
 *
 * - Los mundos se ignoran: hay un solo saldo por jugador.
 * - Sin bancos (hasBankSupport = false): las ciudades tienen su fondo propio.
 * - Los métodos con nombre (String) son de la época anterior a los UUID: el
 *   nombre se traduce a la cuenta con nameToAccount.
 */
final class LegacyVaultEconomy implements Economy {

    private final VaultCoins coins;
    private final VaultText text;
    private final Function<String, UUID> nameToAccount;
    private volatile boolean enabled = true;

    /** @param nameToAccount nombre de jugador (o de cuenta de otro plugin) → id de su cuenta */
    LegacyVaultEconomy(VaultCoins coins, VaultText text, Function<String, UUID> nameToAccount) {
        this.coins = coins;
        this.text = text;
        this.nameToAccount = nameToAccount;
    }

    void disable() {
        enabled = false;
    }

    // ---------- Información ----------

    @Override
    public boolean isEnabled() {
        return enabled;
    }

    @Override
    public String getName() {
        return VaultHook.PROVIDER_NAME;
    }

    @Override
    public boolean hasBankSupport() {
        return false;
    }

    @Override
    public int fractionalDigits() {
        return 0;
    }

    @Override
    public String format(double amount) {
        return text.format(VaultCoins.toPay(BigDecimal.valueOf(Double.isFinite(amount) ? amount : 0)));
    }

    @Override
    public String currencyNamePlural() {
        return text.plural();
    }

    @Override
    public String currencyNameSingular() {
        return text.singular();
    }

    // ---------- Cuentas ----------

    @Override
    public boolean hasAccount(String playerName) {
        return coins.hasAccount(nameToAccount.apply(playerName));
    }

    @Override
    public boolean hasAccount(OfflinePlayer player) {
        return coins.hasAccount(player.getUniqueId());
    }

    @Override
    public boolean hasAccount(String playerName, String worldName) {
        return hasAccount(playerName);
    }

    @Override
    public boolean hasAccount(OfflinePlayer player, String worldName) {
        return hasAccount(player);
    }

    @Override
    public boolean createPlayerAccount(String playerName) {
        return coins.createAccount(nameToAccount.apply(playerName));
    }

    @Override
    public boolean createPlayerAccount(OfflinePlayer player) {
        return coins.createAccount(player.getUniqueId());
    }

    @Override
    public boolean createPlayerAccount(String playerName, String worldName) {
        return createPlayerAccount(playerName);
    }

    @Override
    public boolean createPlayerAccount(OfflinePlayer player, String worldName) {
        return createPlayerAccount(player);
    }

    // ---------- Saldo ----------

    @Override
    public double getBalance(String playerName) {
        return coins.balance(nameToAccount.apply(playerName));
    }

    @Override
    public double getBalance(OfflinePlayer player) {
        return coins.balance(player.getUniqueId());
    }

    @Override
    public double getBalance(String playerName, String world) {
        return getBalance(playerName);
    }

    @Override
    public double getBalance(OfflinePlayer player, String world) {
        return getBalance(player);
    }

    @Override
    public boolean has(String playerName, double amount) {
        return coins.has(nameToAccount.apply(playerName), VaultCoins.fromDouble(amount));
    }

    @Override
    public boolean has(OfflinePlayer player, double amount) {
        return coins.has(player.getUniqueId(), VaultCoins.fromDouble(amount));
    }

    @Override
    public boolean has(String playerName, String worldName, double amount) {
        return has(playerName, amount);
    }

    @Override
    public boolean has(OfflinePlayer player, String worldName, double amount) {
        return has(player, amount);
    }

    // ---------- Cobros y pagos ----------

    @Override
    public EconomyResponse withdrawPlayer(String playerName, double amount) {
        return response(coins.withdraw(nameToAccount.apply(playerName), VaultCoins.fromDouble(amount)));
    }

    @Override
    public EconomyResponse withdrawPlayer(OfflinePlayer player, double amount) {
        return response(coins.withdraw(player.getUniqueId(), VaultCoins.fromDouble(amount)));
    }

    @Override
    public EconomyResponse withdrawPlayer(String playerName, String worldName, double amount) {
        return withdrawPlayer(playerName, amount);
    }

    @Override
    public EconomyResponse withdrawPlayer(OfflinePlayer player, String worldName, double amount) {
        return withdrawPlayer(player, amount);
    }

    @Override
    public EconomyResponse depositPlayer(String playerName, double amount) {
        return response(coins.deposit(nameToAccount.apply(playerName), VaultCoins.fromDouble(amount)));
    }

    @Override
    public EconomyResponse depositPlayer(OfflinePlayer player, double amount) {
        return response(coins.deposit(player.getUniqueId(), VaultCoins.fromDouble(amount)));
    }

    @Override
    public EconomyResponse depositPlayer(String playerName, String worldName, double amount) {
        return depositPlayer(playerName, amount);
    }

    @Override
    public EconomyResponse depositPlayer(OfflinePlayer player, String worldName, double amount) {
        return depositPlayer(player, amount);
    }

    private EconomyResponse response(VaultCoins.Result result) {
        return new EconomyResponse(result.amount(), result.balance(),
                result.success() ? ResponseType.SUCCESS : ResponseType.FAILURE, text.error(result.error()));
    }

    // ---------- Bancos: no hay ----------

    private EconomyResponse noBanks() {
        return new EconomyResponse(0, 0, ResponseType.NOT_IMPLEMENTED, text.error("vault.not-supported"));
    }

    @Override
    public EconomyResponse createBank(String name, String player) {
        return noBanks();
    }

    @Override
    public EconomyResponse createBank(String name, OfflinePlayer player) {
        return noBanks();
    }

    @Override
    public EconomyResponse deleteBank(String name) {
        return noBanks();
    }

    @Override
    public EconomyResponse bankBalance(String name) {
        return noBanks();
    }

    @Override
    public EconomyResponse bankHas(String name, double amount) {
        return noBanks();
    }

    @Override
    public EconomyResponse bankWithdraw(String name, double amount) {
        return noBanks();
    }

    @Override
    public EconomyResponse bankDeposit(String name, double amount) {
        return noBanks();
    }

    @Override
    public EconomyResponse isBankOwner(String name, String playerName) {
        return noBanks();
    }

    @Override
    public EconomyResponse isBankOwner(String name, OfflinePlayer player) {
        return noBanks();
    }

    @Override
    public EconomyResponse isBankMember(String name, String playerName) {
        return noBanks();
    }

    @Override
    public EconomyResponse isBankMember(String name, OfflinePlayer player) {
        return noBanks();
    }

    @Override
    public List<String> getBanks() {
        return List.of();
    }
}
