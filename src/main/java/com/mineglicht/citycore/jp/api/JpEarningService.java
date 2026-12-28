package com.mineglicht.citycore.jp.api;

import java.util.UUID;

/**
 * Obtención de JP con antiexploit, para otros módulos (por ejemplo SYS-07 Recompensas).
 * Se obtiene del ServiceRegistry (lo registra SYS-03 al activarse). Hilo principal.
 *
 * Los demás módulos no suman JP "a mano" cuando el jugador hace algo que ya da JP
 * (matar mobs, minar...): lo piden aquí, para que se respete el mismo enfriamiento
 * de la actividad (jp.earning.&lt;actividad&gt;.cooldown de config.yml).
 */
public interface JpEarningService {

    /** Actividades de jp.earning (sus claves de config.yml). */
    String MOB_KILL = "mob-kill";

    /**
     * Suma JP fijos (sin dado ni tramo de saldo) si el jugador no está en el enfriamiento de
     * la actividad, y lo deja en enfriamiento. Comparte enfriamiento con el JP normal de esa
     * actividad: por ejemplo, el JP por matar un infectado y el de matar un mob normal.
     *
     * @param activity clave de la actividad (por ejemplo {@link #MOB_KILL})
     * @param reason   motivo, para los registros y el evento JpChanged
     * @return los JP sumados, o 0 (cantidad 0 o en enfriamiento)
     * @throws IllegalArgumentException si la actividad no existe
     */
    long earnFixed(UUID playerId, String activity, long amount, String reason);
}
