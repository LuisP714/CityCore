package com.mineglicht.citycore.jp.api;

import java.util.UUID;

/**
 * API de SYS-03 (JP, Job Points) para los demás módulos. Se obtiene del ServiceRegistry.
 *
 * - Todos los métodos se llaman en el hilo principal.
 * - Solo funcionan con jugadores cuyo saldo está cargado: todo jugador conectado
 *   lo está (se carga al entrar al servidor). Con uno no cargado lanzan
 *   IllegalStateException; antes se puede preguntar con isLoaded.
 * - El saldo es un entero y nunca es negativo.
 * - Cada cambio del saldo lanza el evento JpChanged.
 * - Además del saldo, cada jugador tiene sus JP ganados en total (historial):
 *   suben con add y nunca bajan al gastar.
 */
public interface JpService {

    /** true si el saldo del jugador está en memoria (siempre, si está conectado). */
    boolean isLoaded(UUID playerId);

    long getBalance(UUID playerId);

    /**
     * JP ganados en total por el jugador (su historial): suben con add y no bajan
     * al gastar. Es lo que mide el requisito de JP para subir de nivel la ciudad.
     * Implementado por SYS-03; es default solo para no romper otras implementaciones.
     */
    default long getTotalEarned(UUID playerId) {
        throw new UnsupportedOperationException("getTotalEarned no está implementado.");
    }

    /** true si el saldo llega al requisito (un requisito de 0 o menos siempre se cumple). No descuenta nada. */
    boolean meets(UUID playerId, long requirement);

    /**
     * Suma JP al saldo y al total ganado.
     *
     * @param amount 0 o más
     * @param reason motivo, para los registros y el evento (por ejemplo "minería")
     */
    void add(UUID playerId, long amount, String reason);

    /**
     * Descuenta JP solo si el saldo alcanza: comprobar y descontar es un único
     * paso, así que nunca queda negativo. Si no alcanza, no cambia nada.
     *
     * @param amount 0 o más
     */
    SpendResult spend(UUID playerId, long amount, String reason);
}
