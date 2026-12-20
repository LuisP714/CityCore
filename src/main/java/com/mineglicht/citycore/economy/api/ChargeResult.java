package com.mineglicht.citycore.economy.api;

/** Resultado de un cobro al fondo colectivo de una ciudad. */
public enum ChargeResult {
    /** Cobro realizado. */
    OK,
    /** El fondo no tiene saldo suficiente; no se cobró nada. */
    INSUFFICIENT_FUNDS,
    /** Fallo interno; no se cobró nada. */
    ERROR
}
