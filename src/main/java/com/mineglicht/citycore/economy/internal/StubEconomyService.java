package com.mineglicht.citycore.economy.internal;

import java.util.UUID;
import java.util.logging.Logger;

import com.mineglicht.citycore.economy.api.ChargeResult;
import com.mineglicht.citycore.economy.api.EconomyService;

/**
 * Stub de economía para Alpha: no hay fondos reales.
 * Todo cobro se acepta y se anota en la consola, para poder probar la
 * expansión territorial sin el sistema de economía (SYS-05).
 */
public class StubEconomyService implements EconomyService {

    private final Logger logger;

    public StubEconomyService(Logger logger) {
        this.logger = logger;
    }

    /** Sin fondos reales: siempre 0. */
    @Override
    public long getBalance(UUID cityId) {
        return 0;
    }

    @Override
    public ChargeResult charge(UUID cityId, long amount, String reason) {
        checkAmount(amount);
        logger.info("[Economía (stub)] Cobro aceptado: " + amount + " GLICHTCOINS a la ciudad " + cityId
                + " (" + reason + ").");
        return ChargeResult.OK;
    }

    @Override
    public void refund(UUID cityId, long amount) {
        checkAmount(amount);
        logger.info("[Economía (stub)] Devolución: " + amount + " GLICHTCOINS a la ciudad " + cityId + ".");
    }

    private static void checkAmount(long amount) {
        if (amount < 0) {
            throw new IllegalArgumentException("La cantidad no puede ser negativa: " + amount);
        }
    }
}
