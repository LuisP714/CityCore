package com.mineglicht.citycore.economy.api;

import java.util.UUID;

/**
 * Fondo colectivo de las ciudades, en GLICHTCOINS (SYS-05).
 *
 * En Alpha es un stub (StubEconomyService): el sistema real llegará después
 * detrás de esta misma interfaz, sin cambiar a quien la usa.
 * Se usa desde el hilo principal.
 */
public interface EconomyService {

    /** Saldo del fondo colectivo de la ciudad. */
    long getBalance(UUID cityId);

    /**
     * Cobra del fondo colectivo de la ciudad.
     *
     * @param amount mayor o igual que cero
     * @param reason motivo, para los registros (por ejemplo "expansión 10 bloques al norte")
     */
    ChargeResult charge(UUID cityId, long amount, String reason);

    /** Devuelve al fondo un cobro anterior (por ejemplo, si falla una expansión). */
    void refund(UUID cityId, long amount);
}
