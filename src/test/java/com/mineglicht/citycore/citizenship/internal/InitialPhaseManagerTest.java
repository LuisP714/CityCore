package com.mineglicht.citycore.citizenship.internal;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.mineglicht.citycore.citizenship.api.CitizenshipService;

/** La parte que no necesita un servidor: quién está en fase inicial. */
class InitialPhaseManagerTest {

    private static final UUID ANA = UUID.randomUUID();
    private static final UUID CITY = UUID.randomUUID();

    private final FakeCitizenship citizenship = new FakeCitizenship();
    private final InitialPhaseManager phase = new InitialPhaseManager(citizenship, null);

    @Test
    void jugadorNuevoEstaEnFaseInicial() {
        assertTrue(phase.isInInitialPhase(ANA));
    }

    @Test
    void conCiudadYaNoEstaEnFaseInicial() {
        citizenship.join(ANA, CITY);
        assertFalse(phase.isInInitialPhase(ANA));
    }

    @Test
    void siPierdeLaCiudadNoVuelveALaFaseInicial() {
        citizenship.join(ANA, CITY);
        citizenship.remove(ANA);
        assertFalse(phase.isInInitialPhase(ANA));
    }

    /** CitizenshipService mínimo, con la misma regla de "tuvo ciudad" que el real. */
    private static final class FakeCitizenship implements CitizenshipService {
        private final Map<UUID, UUID> cityOf = new HashMap<>();
        private final Set<UUID> hadCity = new HashSet<>();

        void join(UUID player, UUID city) {
            cityOf.put(player, city);
            hadCity.add(player);
        }

        void remove(UUID player) {
            cityOf.remove(player);
        }

        @Override
        public Optional<UUID> getCityOf(UUID playerId) {
            return Optional.ofNullable(cityOf.get(playerId));
        }

        @Override
        public int countCitizens(UUID cityId) {
            return (int) cityOf.values().stream().filter(cityId::equals).count();
        }

        @Override
        public Set<UUID> getCitizens(UUID cityId) {
            Set<UUID> result = new HashSet<>();
            cityOf.forEach((player, city) -> {
                if (city.equals(cityId)) {
                    result.add(player);
                }
            });
            return result;
        }

        @Override
        public boolean hasHadCity(UUID playerId) {
            return hadCity.contains(playerId);
        }
    }
}
