package com.mineglicht.citycore.economy.internal.vault;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.UUID;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import java.util.logging.Logger;

import com.mineglicht.citycore.economy.internal.CoinLedger;

/**
 * Lógica común de los dos adaptadores de Vault (API moderna "vault2" y API
 * antigua de Vault 1). No usa clases de Vault: así se prueba sin servidor.
 *
 * Reglas (el dinero no se crea ni se destruye):
 * - withdraw (otro plugin cobra a un jugador): del jugador al tesoro, todo o nada.
 * - deposit (otro plugin paga a un jugador): del tesoro al jugador; si el tesoro
 *   no alcanza, falla. Una venta entre jugadores es "cobrar y luego pagar": el
 *   cobro mete el dinero en el tesoro justo antes, así que el pago siempre alcanza.
 * - GLICHTCOINS no tiene decimales: un cobro con decimales se redondea hacia
 *   arriba y un pago hacia abajo. La diferencia queda en el tesoro.
 * - Cuentas creadas por otros plugins: un jugador real recibe su cuenta normal
 *   (como al entrar); cualquier otra cuenta se crea vacía, sin emitir dinero.
 *
 * Hilos: algunos plugins llaman a Vault fuera del hilo principal; el CoinLedger
 * está sincronizado, y aquí no se toca ninguna API de Bukkit.
 */
public class VaultCoins {

    /** Identificador de la moneda en Vault (no es texto para el jugador). */
    public static final String CURRENCY_ID = "GLICHTCOINS";

    /** Resultado de un cobro o pago. error es la clave de messages.yml (vault.*), o null si fue bien. */
    public record Result(boolean success, long amount, long balance, String error) {
    }

    private final CoinLedger ledger;
    private final LongSupplier perNewPlayer;
    private final LongSupplier startingBalance;
    private final Predicate<UUID> isRealPlayer;
    private final Logger logger;

    /**
     * @param perNewPlayer    treasury.per-new-player de economy.yml, leído en cada uso
     * @param startingBalance starting-balance de economy.yml, leído en cada uso
     * @param isRealPlayer    true si el id es de un jugador que ha entrado alguna vez al servidor
     */
    public VaultCoins(CoinLedger ledger, LongSupplier perNewPlayer, LongSupplier startingBalance,
                      Predicate<UUID> isRealPlayer, Logger logger) {
        this.ledger = ledger;
        this.perNewPlayer = perNewPlayer;
        this.startingBalance = startingBalance;
        this.isRealPlayer = isRealPlayer;
        this.logger = logger;
    }

    public boolean hasAccount(UUID accountId) {
        return ledger.hasAccount(accountId);
    }

    /**
     * Crea la cuenta si no existe. Un jugador real recibe su cuenta normal (el
     * tesoro suma y le da el saldo inicial, como al entrar); otra cuenta, vacía.
     *
     * @return true si se creó
     */
    public boolean createAccount(UUID accountId) {
        if (ledger.hasAccount(accountId)) {
            return false;
        }
        if (isRealPlayer.test(accountId)) {
            return ledger.openAccount(accountId, perNewPlayer.getAsLong(), startingBalance.getAsLong()).isPresent();
        }
        logger.info("Economía (Vault): cuenta vacía creada para " + accountId + " (no es un jugador).");
        return ledger.createEmptyAccount(accountId);
    }

    public long balance(UUID accountId) {
        return ledger.balance(accountId);
    }

    /** true si la cuenta tiene al menos amount (redondeado hacia arriba). */
    public boolean has(UUID accountId, BigDecimal amount) {
        if (amount == null || amount.signum() < 0) {
            return false;
        }
        return ledger.balance(accountId) >= toCharge(amount);
    }

    /** Otro plugin cobra a la cuenta: va al tesoro. Todo o nada. */
    public Result withdraw(UUID accountId, BigDecimal amount) {
        if (amount == null || amount.signum() < 0) {
            return failure(accountId, "vault.negative");
        }
        if (!ledger.hasAccount(accountId)) {
            return failure(accountId, "vault.no-account");
        }
        long charge = toCharge(amount);
        if (!ledger.payToTreasury(accountId, charge)) {
            return failure(accountId, "vault.insufficient-funds");
        }
        return new Result(true, charge, ledger.balance(accountId), null);
    }

    /** Otro plugin paga a la cuenta: sale del tesoro. Si el tesoro no alcanza, falla. */
    public Result deposit(UUID accountId, BigDecimal amount) {
        if (amount == null || amount.signum() < 0) {
            return failure(accountId, "vault.negative");
        }
        if (!ledger.hasAccount(accountId)) {
            return failure(accountId, "vault.no-account");
        }
        long payment = toPay(amount);
        if (!ledger.payFromTreasury(accountId, payment)) {
            logger.warning("Economía (Vault): el tesoro no alcanzó para pagar " + payment + " a " + accountId + ".");
            return failure(accountId, "vault.treasury-empty");
        }
        return new Result(true, payment, ledger.balance(accountId), null);
    }

    private Result failure(UUID accountId, String errorKey) {
        return new Result(false, 0, ledger.balance(accountId), errorKey);
    }

    /** Un cobro con decimales se redondea hacia arriba: nunca se cobra de menos. */
    static long toCharge(BigDecimal amount) {
        return clamp(amount.setScale(0, RoundingMode.CEILING));
    }

    /** Un pago con decimales se redondea hacia abajo: nunca se paga de más. */
    static long toPay(BigDecimal amount) {
        return clamp(amount.setScale(0, RoundingMode.FLOOR));
    }

    /** Una cantidad más grande que un long no puede existir (no hay tanto dinero): se queda en el máximo. */
    private static long clamp(BigDecimal whole) {
        return whole.compareTo(BigDecimal.valueOf(Long.MAX_VALUE)) > 0 ? Long.MAX_VALUE : whole.longValueExact();
    }

    /** Los adaptadores reciben double en la API antigua: se pasa a BigDecimal sin perder el valor escrito. */
    static BigDecimal fromDouble(double amount) {
        return Double.isFinite(amount) ? BigDecimal.valueOf(amount) : null;
    }
}
