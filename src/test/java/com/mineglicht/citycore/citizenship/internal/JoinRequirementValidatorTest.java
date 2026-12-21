package com.mineglicht.citycore.citizenship.internal;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.mineglicht.citycore.cities.api.CityState;
import com.mineglicht.citycore.jp.api.JpService;
import com.mineglicht.citycore.jp.api.SpendResult;

class JoinRequirementValidatorTest {

    private static final UUID ANA = UUID.randomUUID();

    private final FakeJp jp = new FakeJp();
    private FakeCities cities;
    private CitizenshipServiceImpl citizenship;
    private JoinRequirementValidator validator;
    private long requirement = 50;
    private UUID lugo;

    @BeforeEach
    void setUp() {
        cities = new FakeCities();
        lugo = cities.add("Lugo", CityState.ACTIVE);
        // El repositorio no se usa: estas pruebas no guardan nada.
        citizenship = new CitizenshipServiceImpl(new CitizenshipRepository(), cities, event -> { });
        cities.lookup = citizenship;
        validator = new JoinRequirementValidator(citizenship, jp, () -> requirement);
    }

    @Test
    void sinLosJpNoPuedeElegir() {
        jp.balances.put(ANA, 49L);
        assertFalse(validator.canSelect(ANA));
        assertFalse(citizenship.isSelectionUnlocked(ANA));
    }

    @Test
    void alLlegarAlRequisitoSeDesbloquea() {
        jp.balances.put(ANA, 50L);
        assertTrue(validator.canSelect(ANA));
        assertTrue(citizenship.isSelectionUnlocked(ANA));
        assertTrue(jp.balances.get(ANA) == 50L, "No se gasta nada");
    }

    @Test
    void siLuegoBajaElSaldoSigueDesbloqueado() {
        jp.balances.put(ANA, 60L);
        validator.canSelect(ANA);
        jp.balances.put(ANA, 0L); // gastó JP minando
        assertTrue(validator.canSelect(ANA), "No tiene que volver a reunir los JP");
    }

    @Test
    void tryUnlockSoloAvisaLaPrimeraVez() {
        jp.balances.put(ANA, 50L);
        assertTrue(validator.tryUnlock(ANA));
        assertFalse(validator.tryUnlock(ANA));
    }

    @Test
    void conCiudadYaNoElige() {
        jp.balances.put(ANA, 50L);
        citizenship.join(ANA, lugo, "x");
        assertFalse(validator.canSelect(ANA));
    }

    @Test
    void quienPerdioSuCiudadNoVuelveAElegir() {
        jp.balances.put(ANA, 50L);
        validator.canSelect(ANA);
        citizenship.join(ANA, lugo, "x");
        citizenship.remove(ANA, "admin");
        assertFalse(validator.canSelect(ANA), "Solo un administrador le asigna ciudad");
    }

    @Test
    void saldoNoCargadoNoDesbloquea() {
        assertFalse(validator.canSelect(ANA));
    }

    @Test
    void requisitoCeroDesbloqueaAlMomento() {
        requirement = 0;
        jp.balances.put(ANA, 0L);
        assertTrue(validator.canSelect(ANA));
    }

    /** JpService mínimo: saldos en un mapa. */
    private static final class FakeJp implements JpService {
        final Map<UUID, Long> balances = new HashMap<>();

        @Override
        public boolean isLoaded(UUID playerId) {
            return balances.containsKey(playerId);
        }

        @Override
        public long getBalance(UUID playerId) {
            return balances.get(playerId);
        }

        @Override
        public boolean meets(UUID playerId, long requirement) {
            return getBalance(playerId) >= requirement;
        }

        @Override
        public void add(UUID playerId, long amount, String reason) {
            balances.merge(playerId, amount, Long::sum);
        }

        @Override
        public SpendResult spend(UUID playerId, long amount, String reason) {
            throw new UnsupportedOperationException();
        }
    }
}
