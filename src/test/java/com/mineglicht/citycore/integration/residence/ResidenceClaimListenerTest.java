package com.mineglicht.citycore.integration.residence;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.mineglicht.citycore.integration.region.RegionBounds;
import com.mineglicht.citycore.integration.residence.ResidenceClaimListener.CityAt;
import com.mineglicht.citycore.integration.residence.ResidenceClaimListener.Verdict;

/** La regla de dónde puede un jugador tener una región de Residence (sin Bukkit). */
class ResidenceClaimListenerTest {

    private static final UUID LUGO = UUID.randomUUID();
    private static final UUID VIGO = UUID.randomUUID();

    /** Lugo ocupa x 0..99, z 0..99; Vigo, x 200..299, z 0..99 (mundo "world"). */
    private static final CityAt CITIES = (world, x, z) -> {
        if (!world.equals("world") || z < 0 || z > 99) {
            return Optional.empty();
        }
        if (x >= 0 && x <= 99) {
            return Optional.of(LUGO);
        }
        if (x >= 200 && x <= 299) {
            return Optional.of(VIGO);
        }
        return Optional.empty();
    };

    @Test
    void unCiudadanoPuedeCrearSuRegionEnteraDentroDeSuCiudad() {
        RegionBounds house = new RegionBounds("world", 10, 20, 10, 20);

        assertEquals(Verdict.ALLOWED, ResidenceClaimListener.judge(house, CITIES, Optional.of(LUGO)));
    }

    @Test
    void fueraDeLasCiudadesNoSePuede() {
        RegionBounds house = new RegionBounds("world", 120, 130, 10, 20);

        assertEquals(Verdict.OUTSIDE_CITY, ResidenceClaimListener.judge(house, CITIES, Optional.of(LUGO)));
    }

    @Test
    void aMediasEnElBordeNoSePuede() {
        RegionBounds house = new RegionBounds("world", 90, 110, 10, 20); // x 100..110 queda fuera

        assertEquals(Verdict.OUTSIDE_CITY, ResidenceClaimListener.judge(house, CITIES, Optional.of(LUGO)));
    }

    @Test
    void enOtroMundoNoSePuede() {
        RegionBounds house = new RegionBounds("world_nether", 10, 20, 10, 20);

        assertEquals(Verdict.OUTSIDE_CITY, ResidenceClaimListener.judge(house, CITIES, Optional.of(LUGO)));
    }

    @Test
    void enUnaCiudadAjenaNoSePuede() {
        RegionBounds house = new RegionBounds("world", 210, 220, 10, 20);

        assertEquals(Verdict.NOT_CITIZEN, ResidenceClaimListener.judge(house, CITIES, Optional.of(LUGO)));
    }

    @Test
    void sinCiudadNoSePuedeNiDentroDeUna() {
        RegionBounds house = new RegionBounds("world", 10, 20, 10, 20);

        assertEquals(Verdict.NOT_CITIZEN, ResidenceClaimListener.judge(house, CITIES, Optional.empty()));
    }

    @Test
    void unaRegionQueAbarcaDosCiudadesNoEstaDentroDeNinguna() {
        RegionBounds huge = new RegionBounds("world", 50, 250, 10, 20);

        assertEquals(Optional.empty(), ResidenceClaimListener.cityContaining(huge, CITIES));
    }
}
