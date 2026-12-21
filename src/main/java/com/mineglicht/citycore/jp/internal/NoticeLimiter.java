package com.mineglicht.citycore.jp.internal;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.IntSupplier;
import java.util.function.LongSupplier;

/**
 * Evita llenar el chat: un mismo jugador recibe el aviso "no tienes JP" como
 * mucho una vez cada jp.notice-cooldown segundos (por ejemplo, al picar un
 * mineral bloqueado varias veces seguidas). Se usa desde el hilo principal.
 */
public class NoticeLimiter {

    private final IntSupplier cooldownSeconds;
    private final LongSupplier nanoTime;
    private final Map<UUID, Long> lastNotice = new HashMap<>();

    /** @param nanoTime reloj (System::nanoTime; en las pruebas, uno falso) */
    public NoticeLimiter(IntSupplier cooldownSeconds, LongSupplier nanoTime) {
        this.cooldownSeconds = cooldownSeconds;
        this.nanoTime = nanoTime;
    }

    /** true si se puede avisar ahora (y lo apunta). */
    public boolean tryNotify(UUID playerId) {
        long now = nanoTime.getAsLong();
        long cooldown = cooldownSeconds.getAsInt() * 1_000_000_000L;
        Long last = lastNotice.get(playerId);
        if (last != null && now - last < cooldown) {
            return false;
        }
        lastNotice.put(playerId, now);
        return true;
    }

    /** Al desconectarse, para no acumular jugadores. */
    public void forget(UUID playerId) {
        lastNotice.remove(playerId);
    }
}
