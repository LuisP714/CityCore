package com.mineglicht.citycore.economy.internal;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;

import com.mineglicht.citycore.core.deletion.CityDataParticipant;

/**
 * Al eliminar una ciudad, su fondo colectivo vuelve al tesoro del Estado (el
 * dinero no se destruye). Todo está en memoria: se hace al momento y la fila
 * la borra después el AsyncSaver.
 */
public class EconomyDataParticipant implements CityDataParticipant {

    private final CoinLedger ledger;
    private final Logger logger;

    public EconomyDataParticipant(CoinLedger ledger, Logger logger) {
        this.ledger = ledger;
        this.logger = logger;
    }

    @Override
    public String getName() {
        return EconomyModule.ID;
    }

    @Override
    public CompletableFuture<Void> deleteCityData(UUID cityId) {
        long returned = ledger.closeFund(cityId);
        if (returned > 0) {
            logger.info("Economía: el fondo de la ciudad " + cityId + " (" + returned + ") vuelve al tesoro.");
        }
        return CompletableFuture.completedFuture(null);
    }

    @Override
    public CompletableFuture<Boolean> verify(UUID cityId) {
        return CompletableFuture.completedFuture(!ledger.hasFund(cityId));
    }
}
