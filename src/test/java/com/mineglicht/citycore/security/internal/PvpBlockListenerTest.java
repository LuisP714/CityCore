package com.mineglicht.citycore.security.internal;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;

import org.junit.jupiter.api.Test;

import com.mineglicht.citycore.cities.api.CityState;

class PvpBlockListenerTest {

    private static final Optional<CityState> OUTSIDE = Optional.empty();

    @Test
    void victimaDentroDeUnaCiudadEnRecuperacion() {
        assertTrue(PvpBlockListener.blocks(Optional.of(CityState.RECOVERING), OUTSIDE));
    }

    @Test
    void atacanteDentroDeUnaCiudadEnRecuperacion() {
        assertTrue(PvpBlockListener.blocks(OUTSIDE, Optional.of(CityState.RECOVERING)));
    }

    @Test
    void fueraDeLaRecuperacionNoSeToca() {
        assertFalse(PvpBlockListener.blocks(OUTSIDE, OUTSIDE));
        for (CityState state : CityState.values()) {
            if (state != CityState.RECOVERING) {
                assertFalse(PvpBlockListener.blocks(Optional.of(state), Optional.of(state)));
            }
        }
    }
}
