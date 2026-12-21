package com.mineglicht.citycore.jp.internal;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;

import org.junit.jupiter.api.Test;

class NoticeLimiterTest {

    private static final long SECOND = 1_000_000_000L;
    private static final UUID ANA = UUID.randomUUID();
    private static final UUID LUIS = UUID.randomUUID();

    private long now = 0;
    private int cooldown = 3;
    private final NoticeLimiter limiter = new NoticeLimiter(() -> cooldown, () -> now);

    @Test
    void unAvisoCadaVariosSegundos() {
        assertTrue(limiter.tryNotify(ANA));
        now += 2 * SECOND;
        assertFalse(limiter.tryNotify(ANA));
        now += SECOND;
        assertTrue(limiter.tryNotify(ANA));
    }

    @Test
    void cadaJugadorPorSeparado() {
        assertTrue(limiter.tryNotify(ANA));
        assertTrue(limiter.tryNotify(LUIS));
    }

    @Test
    void conCeroAvisaSiempre() {
        cooldown = 0;
        assertTrue(limiter.tryNotify(ANA));
        assertTrue(limiter.tryNotify(ANA));
    }

    @Test
    void olvidarAlDesconectarse() {
        assertTrue(limiter.tryNotify(ANA));
        limiter.forget(ANA);
        assertTrue(limiter.tryNotify(ANA));
    }
}
