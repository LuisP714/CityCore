package com.mineglicht.citycore.security.internal.siege;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class SiegeStateMachineTest {

    private static final UUID LUGO = UUID.randomUUID();
    private static final UUID FRESNO = UUID.randomUUID();
    private static final UUID ANA = UUID.randomUUID();
    private static final UUID LUIS = UUID.randomUUID();

    private final SiegeStateMachine machine = new SiegeStateMachine();

    @Test
    void unaCiudadSinAsedioNoEstaEnAsedio() {
        assertFalse(machine.isUnderSiege(LUGO));
    }

    @Test
    void elPrimerGolpeEmpiezaElAsedio() {
        assertTrue(machine.start(LUGO, ANA));

        assertTrue(machine.isUnderSiege(LUGO));
        assertEquals(ANA, machine.get(LUGO).orElseThrow().firstAttacker());
        assertFalse(machine.isUnderSiege(FRESNO)); // solo esa ciudad
    }

    @Test
    void unSegundoPrimerGolpeNoReiniciaNada() {
        machine.start(LUGO, ANA);

        assertFalse(machine.start(LUGO, LUIS));
        assertEquals(ANA, machine.get(LUGO).orElseThrow().firstAttacker());
    }

    @Test
    void ganaElAtacante() {
        machine.start(LUGO, ANA);

        assertTrue(machine.attackersWin(LUGO).isPresent());
        assertFalse(machine.isUnderSiege(LUGO));
    }

    @Test
    void ganaElDefensor() {
        machine.start(LUGO, ANA);

        assertTrue(machine.defendersWin(LUGO).isPresent());
        assertFalse(machine.isUnderSiege(LUGO));
    }

    @Test
    void soloHayUnFinal() {
        machine.start(LUGO, ANA);
        machine.attackersWin(LUGO);

        // El temporizador vence justo después: ya no hace nada.
        assertTrue(machine.defendersWin(LUGO).isEmpty());
        assertTrue(machine.cancel(LUGO).isEmpty());
    }

    @Test
    void sinAsedioNingunFinalHaceNada() {
        assertTrue(machine.attackersWin(LUGO).isEmpty());
        assertTrue(machine.defendersWin(LUGO).isEmpty());
        assertTrue(machine.cancel(LUGO).isEmpty());
    }

    @Test
    void cancelarTerminaSinVencedor() {
        machine.start(LUGO, ANA);
        machine.start(FRESNO, LUIS);

        assertTrue(machine.cancel(LUGO).isPresent());
        assertEquals(Set.of(FRESNO), machine.cities());
    }

    @Test
    void trasTerminarSePuedeVolverAAsediar() {
        machine.start(LUGO, ANA);
        machine.defendersWin(LUGO);

        assertTrue(machine.start(LUGO, LUIS));
    }
}
