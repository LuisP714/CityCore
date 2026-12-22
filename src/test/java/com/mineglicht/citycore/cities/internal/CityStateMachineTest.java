package com.mineglicht.citycore.cities.internal;

import static com.mineglicht.citycore.cities.api.CityState.ACTIVE;
import static com.mineglicht.citycore.cities.api.CityState.AT_WAR;
import static com.mineglicht.citycore.cities.api.CityState.BLOCKED;
import static com.mineglicht.citycore.cities.api.CityState.INACTIVE;
import static com.mineglicht.citycore.cities.api.CityState.RECOVERING;
import static com.mineglicht.citycore.cities.api.StateChange.Cause.ADMIN;
import static com.mineglicht.citycore.cities.api.StateChange.Cause.SYSTEM;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.EnumSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.mineglicht.citycore.cities.api.CityState;
import com.mineglicht.citycore.cities.api.StateChange;

class CityStateMachineTest {

    /** Estados a los que se puede pasar desde from con esa causa. */
    private static Set<CityState> targets(CityState from, StateChange.Cause cause) {
        Set<CityState> result = EnumSet.noneOf(CityState.class);
        for (CityState to : CityState.values()) {
            if (CityStateMachine.isAllowed(from, to, cause)) {
                result.add(to);
            }
        }
        return result;
    }

    @Test
    void sys04SoloMueveElCicloDeGuerra() {
        assertEquals(EnumSet.of(AT_WAR), targets(ACTIVE, SYSTEM));
        // A Activa: asedio cancelado sin vencedor (reinicio del servidor, paso 5.6).
        assertEquals(EnumSet.of(RECOVERING, ACTIVE), targets(AT_WAR, SYSTEM));
        assertEquals(EnumSet.of(ACTIVE), targets(RECOVERING, SYSTEM));
        assertEquals(EnumSet.noneOf(CityState.class), targets(INACTIVE, SYSTEM));
        assertEquals(EnumSet.noneOf(CityState.class), targets(BLOCKED, SYSTEM));
    }

    @Test
    void elAdministradorPonInactivaOBloqueadaDesdeCualquierEstado() {
        assertEquals(EnumSet.of(INACTIVE, BLOCKED), targets(ACTIVE, ADMIN));
        assertEquals(EnumSet.of(INACTIVE, BLOCKED), targets(AT_WAR, ADMIN));
        assertEquals(EnumSet.of(INACTIVE, BLOCKED), targets(RECOVERING, ADMIN));
    }

    @Test
    void desdeInactivaOBloqueadaSoloAActivaInactivaOBloqueada() {
        assertEquals(EnumSet.of(ACTIVE, BLOCKED), targets(INACTIVE, ADMIN));
        assertEquals(EnumSet.of(ACTIVE, INACTIVE), targets(BLOCKED, ADMIN));
    }

    @Test
    void ingresoSoloEnActivaYEnRecuperacion() {
        assertEquals(EnumSet.of(ACTIVE, RECOVERING),
                EnumSet.copyOf(java.util.Arrays.stream(CityState.values())
                        .filter(CityStateMachine::acceptsCitizens).toList()));
    }
}
