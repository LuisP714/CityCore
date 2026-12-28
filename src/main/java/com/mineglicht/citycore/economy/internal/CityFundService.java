package com.mineglicht.citycore.economy.internal;

import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

import com.mineglicht.citycore.economy.api.ChargeResult;
import com.mineglicht.citycore.economy.api.EconomyService;

/**
 * Fondo colectivo de las ciudades (EconomyService real, desde el paso 6.3).
 * Lo que paga una ciudad va al tesoro del Estado; una devolución sale del tesoro.
 * Solo se usa en el hilo principal.
 */
public class CityFundService implements EconomyService {

    private final CoinLedger ledger;
    private final Logger logger;

    public CityFundService(CoinLedger ledger, Logger logger) {
        this.ledger = ledger;
        this.logger = logger;
    }

    @Override
    public long getBalance(UUID cityId) {
        return ledger.fund(cityId);
    }

    @Override
    public ChargeResult charge(UUID cityId, long amount, String reason) {
        checkAmount(amount);
        try {
            if (!ledger.fundToTreasury(cityId, amount)) {
                return ChargeResult.INSUFFICIENT_FUNDS;
            }
        } catch (RuntimeException e) {
            logger.log(Level.SEVERE, "Economía: error al cobrar " + amount + " al fondo de la ciudad " + cityId
                    + " (" + reason + ").", e);
            return ChargeResult.ERROR;
        }
        logger.info("Economía: " + amount + " del fondo de la ciudad " + cityId + " al tesoro (" + reason + ").");
        return ChargeResult.OK;
    }

    @Override
    public void refund(UUID cityId, long amount) {
        checkAmount(amount);
        // Devuelve un cobro recién hecho: el tesoro acaba de recibir ese dinero, así que alcanza.
        if (ledger.treasuryToFund(cityId, amount)) {
            logger.info("Economía: devueltos " + amount + " del tesoro al fondo de la ciudad " + cityId + ".");
        } else {
            logger.severe("Economía: el tesoro no alcanzó para devolver " + amount + " a la ciudad " + cityId + ".");
        }
    }

    private static void checkAmount(long amount) {
        if (amount < 0) {
            throw new IllegalArgumentException("La cantidad no puede ser negativa: " + amount);
        }
    }
}
