package com.mineglicht.citycore.economy.internal.vault;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;

import net.milkbowl.vault2.economy.AccountPermission;
import net.milkbowl.vault2.economy.Economy;
import net.milkbowl.vault2.economy.EconomyResponse;
import net.milkbowl.vault2.economy.EconomyResponse.ResponseType;

/**
 * Adaptador de la API moderna de VaultUnlocked (net.milkbowl.vault2.economy.Economy).
 * Toda la lógica está en VaultCoins.
 *
 * - Una sola moneda (GLICHTCOINS) y sin decimales. Las GLICHTMINES no pasan por Vault.
 * - Los mundos se ignoran: hay un solo saldo por jugador.
 * - Sin cuentas compartidas: las ciudades tienen su fondo propio.
 * - No se borran ni se renombran cuentas: borrar destruiría dinero.
 */
final class ModernVaultEconomy implements Economy {

    private final VaultCoins coins;
    private final VaultText text;
    private final Function<UUID, Optional<String>> accountName;
    private final Function<Collection<UUID>, Map<UUID, String>> names;
    private final Supplier<Collection<UUID>> accounts;
    private volatile boolean enabled = true;

    /**
     * @param accountName nombre del jugador de una cuenta (sin consultar a Mojang)
     * @param accounts    ids de todas las cuentas
     * @param names       nombres de varias cuentas a la vez
     */
    ModernVaultEconomy(VaultCoins coins, VaultText text, Function<UUID, Optional<String>> accountName,
                       Supplier<Collection<UUID>> accounts,
                       Function<Collection<UUID>, Map<UUID, String>> names) {
        this.coins = coins;
        this.text = text;
        this.accountName = accountName;
        this.accounts = accounts;
        this.names = names;
    }

    void disable() {
        enabled = false;
    }

    // ---------- Información y moneda ----------

    @Override
    public boolean isEnabled() {
        return enabled;
    }

    @Override
    public String getName() {
        return VaultHook.PROVIDER_NAME;
    }

    @Override
    public boolean hasSharedAccountSupport() {
        return false;
    }

    @Override
    public boolean hasMultiCurrencySupport() {
        return false;
    }

    @Override
    public int fractionalDigits(String pluginName) {
        return 0;
    }

    @Override
    @Deprecated
    public String format(BigDecimal amount) {
        return text.format(amount == null ? 0 : VaultCoins.toPay(amount.max(BigDecimal.ZERO)));
    }

    @Override
    public String format(String pluginName, BigDecimal amount) {
        return format(amount);
    }

    @Override
    @Deprecated
    public String format(BigDecimal amount, String currency) {
        return format(amount);
    }

    @Override
    public String format(String pluginName, BigDecimal amount, String currency) {
        return format(amount);
    }

    @Override
    public boolean hasCurrency(String currency) {
        return isOurCurrency(currency);
    }

    @Override
    public String getDefaultCurrency(String pluginName) {
        return VaultCoins.CURRENCY_ID;
    }

    @Override
    public String defaultCurrencyNamePlural(String pluginName) {
        return text.plural();
    }

    @Override
    public String defaultCurrencyNameSingular(String pluginName) {
        return text.singular();
    }

    @Override
    public Collection<String> currencies() {
        return List.of(VaultCoins.CURRENCY_ID);
    }

    private static boolean isOurCurrency(String currency) {
        return currency == null || currency.isEmpty() || currency.equalsIgnoreCase(VaultCoins.CURRENCY_ID);
    }

    // ---------- Cuentas ----------

    @Override
    @Deprecated
    public boolean createAccount(UUID accountID, String name) {
        return coins.createAccount(accountID);
    }

    @Override
    public boolean createAccount(UUID accountID, String name, boolean player) {
        // Aunque diga "player", VaultCoins solo emite dinero si es un jugador que entró de verdad.
        return coins.createAccount(accountID);
    }

    @Override
    @Deprecated
    public boolean createAccount(UUID accountID, String name, String worldName) {
        return coins.createAccount(accountID);
    }

    @Override
    public boolean createAccount(UUID accountID, String name, String worldName, boolean player) {
        return coins.createAccount(accountID);
    }

    @Override
    public Map<UUID, String> getUUIDNameMap() {
        return names.apply(accounts.get());
    }

    @Override
    public Optional<String> getAccountName(UUID accountID) {
        return coins.hasAccount(accountID) ? accountName.apply(accountID) : Optional.empty();
    }

    @Override
    public boolean hasAccount(UUID accountID) {
        return coins.hasAccount(accountID);
    }

    @Override
    public boolean hasAccount(UUID accountID, String worldName) {
        return coins.hasAccount(accountID);
    }

    @Override
    public boolean renameAccount(UUID accountID, String name) {
        return false; // los nombres son los de los jugadores; no se guardan aparte
    }

    @Override
    public boolean renameAccount(String pluginName, UUID accountID, String name) {
        return false;
    }

    @Override
    public boolean deleteAccount(String pluginName, UUID accountID) {
        return false; // borrar una cuenta destruiría su dinero
    }

    @Override
    public boolean accountSupportsCurrency(String pluginName, UUID accountID, String currency) {
        return coins.hasAccount(accountID) && isOurCurrency(currency);
    }

    @Override
    public boolean accountSupportsCurrency(String pluginName, UUID accountID, String currency, String world) {
        return accountSupportsCurrency(pluginName, accountID, currency);
    }

    // ---------- Saldo ----------

    @Override
    @Deprecated
    public BigDecimal getBalance(String pluginName, UUID accountID) {
        return BigDecimal.valueOf(coins.balance(accountID));
    }

    @Override
    @Deprecated
    public BigDecimal getBalance(String pluginName, UUID accountID, String world) {
        return getBalance(pluginName, accountID);
    }

    @Override
    @Deprecated
    public BigDecimal getBalance(String pluginName, UUID accountID, String world, String currency) {
        return isOurCurrency(currency) ? getBalance(pluginName, accountID) : BigDecimal.ZERO;
    }

    @Override
    public boolean has(String pluginName, UUID accountID, BigDecimal amount) {
        return coins.has(accountID, amount);
    }

    @Override
    public boolean has(String pluginName, UUID accountID, String worldName, BigDecimal amount) {
        return coins.has(accountID, amount);
    }

    @Override
    public boolean has(String pluginName, UUID accountID, String worldName, String currency, BigDecimal amount) {
        return isOurCurrency(currency) && coins.has(accountID, amount);
    }

    // ---------- Cobros y pagos ----------

    @Override
    public EconomyResponse withdraw(String pluginName, UUID accountID, BigDecimal amount) {
        return response(coins.withdraw(accountID, amount));
    }

    @Override
    public EconomyResponse withdraw(String pluginName, UUID accountID, String worldName, BigDecimal amount) {
        return withdraw(pluginName, accountID, amount);
    }

    @Override
    public EconomyResponse withdraw(String pluginName, UUID accountID, String worldName, String currency,
                                    BigDecimal amount) {
        return isOurCurrency(currency) ? withdraw(pluginName, accountID, amount) : otherCurrency(accountID);
    }

    @Override
    public EconomyResponse deposit(String pluginName, UUID accountID, BigDecimal amount) {
        return response(coins.deposit(accountID, amount));
    }

    @Override
    public EconomyResponse deposit(String pluginName, UUID accountID, String worldName, BigDecimal amount) {
        return deposit(pluginName, accountID, amount);
    }

    @Override
    public EconomyResponse deposit(String pluginName, UUID accountID, String worldName, String currency,
                                   BigDecimal amount) {
        return isOurCurrency(currency) ? deposit(pluginName, accountID, amount) : otherCurrency(accountID);
    }

    private EconomyResponse response(VaultCoins.Result result) {
        return new EconomyResponse(BigDecimal.valueOf(result.amount()), BigDecimal.valueOf(result.balance()),
                result.success() ? ResponseType.SUCCESS : ResponseType.FAILURE, text.error(result.error()));
    }

    private EconomyResponse otherCurrency(UUID accountID) {
        return new EconomyResponse(BigDecimal.ZERO, BigDecimal.valueOf(coins.balance(accountID)),
                ResponseType.FAILURE, text.error("vault.unknown-currency"));
    }

    // ---------- Cuentas compartidas: no hay ----------

    @Override
    public boolean createSharedAccount(String pluginName, UUID accountID, String name, UUID owner) {
        return false;
    }

    @Override
    public boolean isAccountOwner(String pluginName, UUID accountID, UUID uuid) {
        return accountID.equals(uuid); // cada cuenta es de su jugador
    }

    @Override
    public boolean setOwner(String pluginName, UUID accountID, UUID uuid) {
        return false;
    }

    @Override
    public boolean isAccountMember(String pluginName, UUID accountID, UUID uuid) {
        return accountID.equals(uuid);
    }

    @Override
    public boolean addAccountMember(String pluginName, UUID accountID, UUID uuid) {
        return false;
    }

    @Override
    public boolean addAccountMember(String pluginName, UUID accountID, UUID uuid,
                                    AccountPermission... initialPermissions) {
        return false;
    }

    @Override
    public boolean removeAccountMember(String pluginName, UUID accountID, UUID uuid) {
        return false;
    }

    @Override
    public boolean hasAccountPermission(String pluginName, UUID accountID, UUID uuid, AccountPermission permission) {
        return accountID.equals(uuid);
    }

    @Override
    public boolean updateAccountPermission(String pluginName, UUID accountID, UUID uuid, AccountPermission permission,
                                           boolean value) {
        return false;
    }
}
