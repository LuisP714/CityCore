package com.mineglicht.citycore.security.internal.siege;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import com.mineglicht.citycore.cities.api.CityState;
import com.mineglicht.citycore.security.internal.siege.AttackListener.Outcome;

class AttackListenerTest {

    @Test
    void unCiudadanoNuncaDañaASusGolems() {
        for (CityState state : CityState.values()) {
            assertEquals(Outcome.OWN_CITY, AttackListener.decide(true, state, false, false));
            assertEquals(Outcome.OWN_CITY, AttackListener.decide(true, state, false, true));
        }
    }

    @Test
    void conLaCiudadActivaElGolpeIniciaUnAtaque() {
        assertEquals(Outcome.START_ATTACK, AttackListener.decide(false, CityState.ACTIVE, false, false));
    }

    @Test
    void conUnAsedioEnCursoElGolpeCuenta() {
        assertEquals(Outcome.SIEGE_HIT, AttackListener.decide(false, CityState.AT_WAR, false, true));
    }

    @Test
    void siUnAdminCambiaElEstadoEnMitadDelAsedioSonInvulnerables() {
        assertEquals(Outcome.INVULNERABLE, AttackListener.decide(false, CityState.INACTIVE, false, true));
        assertEquals(Outcome.INVULNERABLE, AttackListener.decide(false, CityState.BLOCKED, false, true));
    }

    @Test
    void sinAsedioYSinEstarActivaSonInvulnerables() {
        assertEquals(Outcome.INVULNERABLE, AttackListener.decide(false, CityState.AT_WAR, false, false));
        assertEquals(Outcome.INVULNERABLE, AttackListener.decide(false, CityState.RECOVERING, false, false));
        assertEquals(Outcome.INVULNERABLE, AttackListener.decide(false, CityState.INACTIVE, false, false));
        assertEquals(Outcome.INVULNERABLE, AttackListener.decide(false, CityState.BLOCKED, false, false));
    }

    @Test
    void unaCiudadEnEliminacionNoSePuedeAtacar() {
        assertEquals(Outcome.INVULNERABLE, AttackListener.decide(false, CityState.ACTIVE, true, false));
        assertEquals(Outcome.INVULNERABLE, AttackListener.decide(false, CityState.AT_WAR, true, true));
    }
}
