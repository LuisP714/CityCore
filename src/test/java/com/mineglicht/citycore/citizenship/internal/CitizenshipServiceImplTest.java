package com.mineglicht.citycore.citizenship.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;

import org.bukkit.event.Event;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.mineglicht.citycore.cities.api.City;
import com.mineglicht.citycore.cities.api.CityLocation;
import com.mineglicht.citycore.cities.api.CityService;
import com.mineglicht.citycore.cities.api.CityState;
import com.mineglicht.citycore.cities.api.StateChange;
import com.mineglicht.citycore.citizenship.api.events.CitizenJoined;
import com.mineglicht.citycore.citizenship.api.events.CitizenRemoved;
import com.mineglicht.citycore.core.storage.AsyncSaver;
import com.mineglicht.citycore.core.storage.DatabaseProvider;
import com.mineglicht.citycore.core.storage.MigrationRunner;

class CitizenshipServiceImplTest {

    private static final Logger LOGGER = Logger.getLogger("CitizenshipServiceImplTest");
    private static final UUID ANA = UUID.randomUUID();
    private static final UUID LUIS = UUID.randomUUID();
    private static final UUID EVA = UUID.randomUUID();

    @TempDir
    Path folder;

    private DatabaseProvider database;
    private final CitizenshipRepository repository = new CitizenshipRepository();
    private final List<Event> events = new ArrayList<>();
    private FakeCities cities;
    private CitizenshipServiceImpl citizenship;
    private AsyncSaver saver;
    private UUID lugo;
    private UUID fresno;

    @BeforeEach
    void setUp() {
        database = new DatabaseProvider(folder.resolve("test.db"), LOGGER);
        database.open();
        new MigrationRunner(database).migrate(CitizenshipRepository.MODULE_ID, CitizenshipRepository.MIGRATIONS)
                .join();
        cities = new FakeCities();
        lugo = cities.add("Lugo", CityState.ACTIVE);
        fresno = cities.add("Fresno", CityState.ACTIVE);
        citizenship = newService();
    }

    @AfterEach
    void tearDown() {
        database.close();
    }

    private CitizenshipServiceImpl newService() {
        CitizenshipServiceImpl service = new CitizenshipServiceImpl(repository, cities, events::add);
        cities.lookup = service;
        saver = new AsyncSaver(database, LOGGER, Runnable::run);
        saver.register("citizenship", service);
        return service;
    }

    @Test
    void entrarEnUnaCiudad() {
        assertEquals(JoinResult.OK, citizenship.join(ANA, lugo, "prueba"));
        assertEquals(Optional.of(lugo), citizenship.getCityOf(ANA));
        assertEquals(1, citizenship.countCitizens(lugo));
        assertEquals(Set.of(ANA), citizenship.getCitizens(lugo));
        assertTrue(citizenship.hasHadCity(ANA));

        CitizenJoined event = assertInstanceOf(CitizenJoined.class, events.getFirst());
        assertEquals(ANA, event.getPlayerId());
        assertEquals(lugo, event.getCityId());
        assertEquals("prueba", event.getReason());
    }

    @Test
    void jugadorNuevoNoTieneCiudad() {
        assertEquals(Optional.empty(), citizenship.getCityOf(ANA));
        assertFalse(citizenship.hasHadCity(ANA), "Nunca tuvo ciudad: fase inicial");
        assertEquals(0, citizenship.countCitizens(lugo));
        assertEquals(Set.of(), citizenship.getCitizens(lugo));
    }

    @Test
    void soloUnaCiudadPorJugador() {
        citizenship.join(ANA, lugo, "x");
        assertEquals(JoinResult.ALREADY_CITIZEN, citizenship.join(ANA, fresno, "x"));
        assertEquals(JoinResult.ALREADY_CITIZEN, citizenship.join(ANA, lugo, "x"));
        assertEquals(Optional.of(lugo), citizenship.getCityOf(ANA));
        assertEquals(1, events.size());
    }

    @Test
    void ciudadQueNoExiste() {
        assertEquals(JoinResult.CITY_NOT_FOUND, citizenship.join(ANA, UUID.randomUUID(), "x"));
        assertFalse(citizenship.hasHadCity(ANA));
        assertTrue(events.isEmpty());
    }

    @Test
    void ciudadLlena() {
        cities.capacity = 1;
        citizenship.join(ANA, lugo, "x");
        assertEquals(JoinResult.CITY_FULL, citizenship.join(LUIS, lugo, "x"));
        assertEquals(1, citizenship.countCitizens(lugo));
    }

    @Test
    void ciudadQueNoAceptaPorSuEstado() {
        cities.setState(lugo, CityState.AT_WAR);
        assertEquals(JoinResult.CITY_NOT_ACCEPTING, citizenship.join(ANA, lugo, "x"));
        cities.setState(lugo, CityState.INACTIVE);
        assertEquals(JoinResult.CITY_NOT_ACCEPTING, citizenship.join(ANA, lugo, "x"));
        cities.setState(lugo, CityState.RECOVERING);
        assertEquals(JoinResult.OK, citizenship.join(ANA, lugo, "x"), "En recuperación sí acepta");
    }

    @Test
    void quitarLaCiudad() {
        citizenship.join(ANA, lugo, "x");
        citizenship.join(LUIS, lugo, "x");
        events.clear();

        assertEquals(Optional.of(lugo), citizenship.remove(ANA, "admin"));
        assertEquals(Optional.empty(), citizenship.getCityOf(ANA));
        assertTrue(citizenship.hasHadCity(ANA), "Sin ciudad, pero no vuelve a la fase inicial");
        assertEquals(Set.of(LUIS), citizenship.getCitizens(lugo));

        CitizenRemoved event = assertInstanceOf(CitizenRemoved.class, events.getFirst());
        assertEquals(lugo, event.getCityId());
        assertEquals("admin", event.getReason());
    }

    @Test
    void quitarAQuienNoTieneCiudadNoHaceNada() {
        assertEquals(Optional.empty(), citizenship.remove(ANA, "x"));
        assertTrue(events.isEmpty());
        assertNull(citizenship.snapshot());
    }

    @Test
    void trasQuitarlaPuedeEntrarEnOtra() {
        citizenship.join(ANA, lugo, "x");
        citizenship.remove(ANA, "x");
        assertEquals(JoinResult.OK, citizenship.join(ANA, fresno, "x"));
        assertEquals(0, citizenship.countCitizens(lugo));
        assertEquals(1, citizenship.countCitizens(fresno));
    }

    @Test
    void seGuardaYSeVuelveACargar() {
        citizenship.join(ANA, lugo, "x");
        citizenship.join(LUIS, fresno, "x");
        citizenship.join(EVA, lugo, "x");
        citizenship.remove(EVA, "x");
        saver.saveNow().join();

        // Un servicio nuevo (como tras reiniciar el servidor) con lo que hay en la base de datos.
        List<CitizenshipRepository.Row> rows = database.submit(repository::loadAll).join();
        CitizenshipServiceImpl reloaded = newService();
        reloaded.load(rows);

        assertEquals(Optional.of(lugo), reloaded.getCityOf(ANA));
        assertEquals(Optional.of(fresno), reloaded.getCityOf(LUIS));
        assertEquals(Optional.empty(), reloaded.getCityOf(EVA));
        assertTrue(reloaded.hasHadCity(EVA), "La fila se conserva con la ciudad vacía");
        assertEquals(Set.of(lugo, fresno), reloaded.getCitiesWithCitizens());
        assertNull(reloaded.snapshot(), "Cargar no es un cambio");
    }

    @Test
    void siFallaElGuardadoSeReintenta() {
        citizenship.join(ANA, lugo, "x");
        assertNotNull(citizenship.snapshot());
        assertNull(citizenship.snapshot(), "Ya no hay cambios pendientes");
        citizenship.onSaveFailed();
        assertNotNull(citizenship.snapshot(), "Vuelve a estar pendiente");
    }

    /**
     * CityService de prueba: solo lo que usa la ciudadanía. canAcceptCitizens sigue
     * la regla de la especificación (Activa o En recuperación, sin eliminación, con plaza).
     */
    private static final class FakeCities implements CityService {
        private final Map<UUID, City> cities = new HashMap<>();
        int capacity = 20;
        CitizenshipServiceImpl lookup;

        UUID add(String name, CityState state) {
            UUID id = UUID.randomUUID();
            cities.put(id, new City(id, name, name.toLowerCase(), Instant.EPOCH, state,
                    new CityLocation("world", 0, 64, 0, 0, 0), null, false));
            return id;
        }

        void setState(UUID id, CityState state) {
            cities.put(id, cities.get(id).withState(state));
        }

        @Override
        public Optional<City> getCity(UUID cityId) {
            return Optional.ofNullable(cities.get(cityId));
        }

        @Override
        public Optional<City> getCityByKey(String key) {
            return cities.values().stream().filter(c -> c.key().equals(key)).findFirst();
        }

        @Override
        public Optional<City> getCityByPlayer(UUID playerId) {
            return lookup.getCityOf(playerId).flatMap(this::getCity);
        }

        @Override
        public Collection<City> getCities() {
            return cities.values();
        }

        @Override
        public Optional<CityState> getState(UUID cityId) {
            return getCity(cityId).map(City::state);
        }

        @Override
        public StateChange.Result setState(UUID cityId, CityState state, StateChange.Cause cause) {
            throw new UnsupportedOperationException();
        }

        @Override
        public int getCapacity() {
            return capacity;
        }

        @Override
        public int countCitizens(UUID cityId) {
            return lookup.countCitizens(cityId);
        }

        @Override
        public boolean canAcceptCitizens(UUID cityId) {
            City city = cities.get(cityId);
            return city != null && !city.pendingDeletion()
                    && (city.state() == CityState.ACTIVE || city.state() == CityState.RECOVERING)
                    && countCitizens(cityId) < capacity;
        }
    }
}
