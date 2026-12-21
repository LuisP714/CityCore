package com.mineglicht.citycore.security.internal.siege;

import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.UUID;

import org.junit.jupiter.api.Test;

class SiegeManagerTest {

    @Test
    void unaCiudadSinAsedioNoEstaEnAsedio() {
        SiegeManager sieges = new SiegeManager();

        assertFalse(sieges.isUnderSiege(UUID.randomUUID()));
    }
}
