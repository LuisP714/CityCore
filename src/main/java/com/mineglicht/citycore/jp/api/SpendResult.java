package com.mineglicht.citycore.jp.api;

/** Resultado de JpService.spend. */
public enum SpendResult {
    /** Se descontó. */
    OK,
    /** El saldo no alcanzaba: no se descontó nada. */
    INSUFFICIENT
}
