package com.mineglicht.citycore.citizenship.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;

import org.bukkit.event.Event;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.mineglicht.citycore.cities.api.CityState;
import com.mineglicht.citycore.citizenship.api.events.CitizenJoined;
import com.mineglicht.citycore.citizenship.api.events.CitizenRemoved;
import com.mineglicht.citycore.integration.residence.RegionBounds;
import com.mineglicht.citycore.integration.residence.ResidenceAdapter;

/** Paso 4.5: miembros de la región de Residence y eliminación de ciudades. */
class CitizenshipDeletionAndRegionTest {

    private static final Logger LOGGER = Logger.getLogger("CitizenshipDeletionAndRegionTest");
    private static final UUID ANA = UUID.randomUUID();
    private static final UUID LUIS = UUID.randomUUID();
    private static final UUID EVA = UUID.randomUUID();

    private final FakeResidence residence = new FakeResidence();
    /** Los eventos se pasan a CitizenRegionSync, como haría Bukkit. */
    private final List<Event> events = new ArrayList<>();
    private FakeCities cities;
    private CitizenshipServiceImpl citizenship;
    private CitizenRegionSync sync;
    private UUID lugo;
    private UUID fresno;

    @BeforeEach
    void setUp() {
        cities = new FakeCities();
        lugo = cities.add("Lugo", CityState.ACTIVE);
        fresno = cities.add("Fresno", CityState.ACTIVE);
        citizenship = new CitizenshipServiceImpl(new CitizenshipRepository(), cities, this::dispatch);
        cities.lookup = citizenship;
        sync = new CitizenRegionSync(residence, citizenship, LOGGER);
        residence.regions.addAll(Set.of(lugo, fresno));
    }

    private void dispatch(Event event) {
        events.add(event);
        if (event instanceof CitizenJoined joined) {
            sync.onJoined(joined);
        } else if (event instanceof CitizenRemoved removed) {
            sync.onRemoved(removed);
        }
    }

    // ---------- Miembros de la región ----------

    @Test
    void alEntrarEsMiembroDeLaRegion() {
        citizenship.join(ANA, lugo, "x");
        assertTrue(residence.isMember(lugo, ANA));
    }

    @Test
    void alSalirDejaDeSerMiembro() {
        citizenship.join(ANA, lugo, "x");
        citizenship.remove(ANA, "admin");
        assertFalse(residence.isMember(lugo, ANA));
    }

    @Test
    void alReasignarCambiaDeRegion() {
        citizenship.join(ANA, lugo, "x");
        citizenship.reassign(ANA, fresno, "admin");
        assertFalse(residence.isMember(lugo, ANA));
        assertTrue(residence.isMember(fresno, ANA));
    }

    @Test
    void alArrancarSeSincronizanTodos() {
        // Ciudadanos cargados de la base de datos (sin eventos), como al arrancar el servidor.
        citizenship.load(List.of(new CitizenshipRepository.Row(ANA, lugo), new CitizenshipRepository.Row(LUIS, fresno),
                new CitizenshipRepository.Row(EVA, null)), List.of());

        assertEquals(0, sync.syncAll());
        assertTrue(residence.isMember(lugo, ANA));
        assertTrue(residence.isMember(fresno, LUIS));
        assertFalse(residence.isMember(lugo, EVA), "Sin ciudad no es miembro de nada");
    }

    @Test
    void siUnaCiudadNoTieneRegionSeCuentaElFallo() {
        residence.regions.remove(fresno);
        citizenship.load(List.of(new CitizenshipRepository.Row(ANA, lugo), new CitizenshipRepository.Row(LUIS, fresno)),
                List.of());
        assertEquals(1, sync.syncAll());
    }

    // ---------- Eliminación de la ciudad ----------

    @Test
    void eliminarLaCiudadDejaASusCiudadanosSinCiudad() {
        List<String> notified = new ArrayList<>();
        CitizenshipDataParticipant participant = new CitizenshipDataParticipant(citizenship, cities,
                (player, city) -> notified.add(player + ":" + city));
        citizenship.join(ANA, lugo, "x");
        citizenship.join(LUIS, lugo, "x");
        citizenship.join(EVA, fresno, "x");

        assertFalse(participant.verify(lugo).join(), "Aún tiene ciudadanos");
        participant.deleteCityData(lugo).join();

        assertTrue(participant.verify(lugo).join());
        assertEquals(Optional.empty(), citizenship.getCityOf(ANA));
        assertEquals(Optional.empty(), citizenship.getCityOf(LUIS));
        assertTrue(citizenship.hasHadCity(ANA), "No vuelve a la fase inicial");
        assertEquals(Optional.of(fresno), citizenship.getCityOf(EVA), "Las demás ciudades no se tocan");
        assertFalse(residence.isMember(lugo, ANA));
        assertEquals(Set.of(ANA + ":Lugo", LUIS + ":Lugo"), new HashSet<>(notified));

        CitizenRemoved removed = (CitizenRemoved) events.stream().filter(CitizenRemoved.class::isInstance)
                .findFirst().orElseThrow();
        assertEquals(CitizenshipDataParticipant.REASON, removed.getReason());
    }

    @Test
    void eliminarUnaCiudadSinCiudadanosNoHaceNada() {
        CitizenshipDataParticipant participant = new CitizenshipDataParticipant(citizenship, cities,
                (player, city) -> { });
        participant.deleteCityData(lugo).join();
        assertTrue(participant.verify(lugo).join());
        assertTrue(events.isEmpty());
    }

    @Test
    void conLaRegionYaBorradaQuitarMiembrosNoFalla() {
        // El participante de Residence se ejecuta antes y borra la región.
        citizenship.join(ANA, lugo, "x");
        residence.deleteRegion(lugo);
        CitizenshipDataParticipant participant = new CitizenshipDataParticipant(citizenship, cities,
                (player, city) -> { });

        participant.deleteCityData(lugo).join();
        assertTrue(participant.verify(lugo).join());
        assertEquals(Optional.empty(), citizenship.getCityOf(ANA));
    }

    /** ResidenceAdapter de prueba: regiones y miembros en memoria. */
    private static final class FakeResidence implements ResidenceAdapter {
        final Set<UUID> regions = new HashSet<>();
        final Map<UUID, Set<UUID>> members = new HashMap<>();

        boolean isMember(UUID city, UUID player) {
            return members.getOrDefault(city, Set.of()).contains(player);
        }

        @Override
        public boolean addMember(UUID cityId, UUID playerId) {
            if (!regions.contains(cityId)) {
                return false;
            }
            members.computeIfAbsent(cityId, id -> new HashSet<>()).add(playerId);
            return true;
        }

        @Override
        public boolean removeMember(UUID cityId, UUID playerId) {
            Set<UUID> cityMembers = members.get(cityId);
            if (cityMembers != null) {
                cityMembers.remove(playerId);
            }
            return true; // sin región también cuenta como hecho
        }

        @Override
        public boolean createRegion(UUID cityId, RegionBounds bounds) {
            return regions.add(cityId);
        }

        @Override
        public boolean resizeRegion(UUID cityId, RegionBounds bounds) {
            return regions.contains(cityId);
        }

        @Override
        public boolean deleteRegion(UUID cityId) {
            regions.remove(cityId);
            members.remove(cityId);
            return true;
        }

        @Override
        public boolean setProtection(UUID cityId, boolean enabled) {
            return regions.contains(cityId);
        }

        @Override
        public boolean hasRegion(UUID cityId) {
            return regions.contains(cityId);
        }
    }
}
