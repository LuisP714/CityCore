package com.mineglicht.citycore.cities.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Logger;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.Event;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.mineglicht.citycore.cities.api.CitizenLookup;
import com.mineglicht.citycore.cities.api.City;
import com.mineglicht.citycore.cities.api.CityLocation;
import com.mineglicht.citycore.cities.api.CityState;
import com.mineglicht.citycore.cities.api.StateChange;
import com.mineglicht.citycore.cities.api.events.CityCreated;
import com.mineglicht.citycore.cities.api.events.CityDeleted;
import com.mineglicht.citycore.cities.api.events.CityStateChanged;
import com.mineglicht.citycore.cities.territory.api.Territory;
import com.mineglicht.citycore.cities.territory.internal.SizeLimits;
import com.mineglicht.citycore.cities.territory.internal.TerritoryRepository;
import com.mineglicht.citycore.cities.territory.internal.TerritoryServiceImpl;
import com.mineglicht.citycore.core.storage.AsyncSaver;
import com.mineglicht.citycore.core.storage.DatabaseProvider;
import com.mineglicht.citycore.core.storage.MigrationRunner;
import com.mineglicht.citycore.integration.residence.PendingResidenceAdapter;

class CityServiceImplTest {

    private static final Logger LOGGER = Logger.getLogger("CityServiceImplTest");
    private static final CityLocation SPAWN = new CityLocation("world", 100.5, 64, -20.5, 90, 0);

    /** Posiciones lejanas entre sí, para que los territorios iniciales (50×50) no choquen. */
    private static CityLocation at(int x) {
        return new CityLocation("world", x, 64, 0, 0, 0);
    }
    private static final Instant NOW = Instant.parse("2026-12-20T12:00:00Z");

    @TempDir
    Path folder;

    private DatabaseProvider database;
    private final CityRepository repository = new CityRepository();
    private final TerritoryRepository territoryRepository = new TerritoryRepository();
    private final PendingResidenceAdapter residence = new PendingResidenceAdapter(LOGGER);
    private final List<Event> events = new ArrayList<>();

    /** Valores de config.yml que la prueba puede cambiar. */
    private int maxCities = 4;
    private int capacity = 2;
    private int minDistance = 0;
    /** Tabla territory.max-size-per-level de prueba: nivel 1 hasta 100×100. */
    private final YamlConfiguration sizeTable = new YamlConfiguration();

    /** "SYS-02" falso: jugador → ciudad. Vacío = aún no hay ciudadanía. */
    private final Map<UUID, UUID> citizens = new HashMap<>();
    private Optional<CitizenLookup> lookup = Optional.empty();

    private AsyncSaver saver;
    private TerritoryServiceImpl territories;
    private CityServiceImpl cities;

    @BeforeEach
    void setUp() {
        database = new DatabaseProvider(folder.resolve("test.db"), LOGGER);
        database.open();
        MigrationRunner migrations = new MigrationRunner(database);
        migrations.migrate(CityRepository.MODULE_ID, CityRepository.MIGRATIONS).join();
        migrations.migrate(TerritoryRepository.MODULE_ID, TerritoryRepository.MIGRATIONS).join();
        sizeTable.set("1.width", 100);
        sizeTable.set("1.length", 100);
        cities = newService();
    }

    @AfterEach
    void tearDown() {
        database.close();
    }

    /** Como al arrancar el plugin: carga de la base de datos y se apunta al guardado. */
    private CityServiceImpl newService() {
        territories = new TerritoryServiceImpl(territoryRepository, new SizeLimits(() -> sizeTable),
                () -> minDistance, () -> 50, () -> 50);
        territories.load(database.submit(territoryRepository::loadAll).join());
        CapacityManager capacityManager = new CapacityManager(() -> capacity, () -> lookup);
        CityServiceImpl service = new CityServiceImpl(repository, capacityManager, () -> maxCities, territories,
                residence, cityId -> 1, events::add, () -> NOW);
        service.load(database.submit(repository::loadAll).join());
        saver = new AsyncSaver(database, LOGGER, Runnable::run);
        saver.register("cities", service);
        saver.register("cities.territory", territories); // después de las ciudades, como en el plugin
        return service;
    }

    private void enableCitizenship() {
        lookup = Optional.of(new CitizenLookup() {
            @Override
            public Optional<UUID> getCityOf(UUID playerId) {
                return Optional.ofNullable(citizens.get(playerId));
            }

            @Override
            public int countCitizens(UUID cityId) {
                return (int) citizens.values().stream().filter(cityId::equals).count();
            }
        });
    }

    @Test
    void crearUnaCiudad() {
        City city = cities.createCity("La Rinconada", SPAWN);

        assertEquals("La Rinconada", city.name());
        assertEquals("la-rinconada", city.key());
        assertEquals(CityState.ACTIVE, city.state());
        assertEquals(SPAWN, city.spawn());
        assertEquals(NOW, city.createdAt());
        assertEquals(city, cities.getCityByKey("LA-RINCONADA").orElseThrow());
        assertInstanceOf(CityCreated.class, events.get(0));
    }

    @Test
    void nombreRepetidoSeRechazaAunqueCambienMayusculasOTildes() {
        cities.createCity("Lugo", SPAWN);

        assertThrows(CityException.class, () -> cities.createCity("LUGO", SPAWN));
        assertThrows(CityException.class, () -> cities.createCity("Lúgo", SPAWN));
    }

    @Test
    void respetaElMaximoDeCiudades() {
        maxCities = 2;
        cities.createCity("Vandellos", at(0));
        cities.createCity("Lugo", at(1000));

        assertThrows(CityException.class, () -> cities.createCity("Fresno", at(2000)));
    }

    @Test
    void bajarElMaximoNoBorraCiudades() {
        cities.createCity("Vandellos", at(0));
        cities.createCity("Lugo", at(1000));
        maxCities = 1;

        assertEquals(2, cities.getCities().size());
        assertThrows(CityException.class, () -> cities.createCity("Fresno", at(2000)));
    }

    @Test
    void cambioDeEstadoLanzaElEvento() {
        City city = cities.createCity("Lugo", SPAWN);
        events.clear();

        assertEquals(StateChange.Result.CHANGED, cities.setState(city.id(), CityState.AT_WAR, StateChange.Cause.SYSTEM));

        CityStateChanged event = assertInstanceOf(CityStateChanged.class, events.get(0));
        assertEquals(CityState.ACTIVE, event.getOldState());
        assertEquals(CityState.AT_WAR, event.getNewState());
        assertEquals(StateChange.Cause.SYSTEM, event.getCause());
    }

    @Test
    void resultadosDeCambioDeEstado() {
        City city = cities.createCity("Lugo", SPAWN);

        assertEquals(StateChange.Result.NO_CHANGE, cities.setState(city.id(), CityState.ACTIVE, StateChange.Cause.ADMIN));
        assertEquals(StateChange.Result.INVALID_TRANSITION,
                cities.setState(city.id(), CityState.AT_WAR, StateChange.Cause.ADMIN));
        assertEquals(StateChange.Result.CITY_NOT_FOUND,
                cities.setState(UUID.randomUUID(), CityState.BLOCKED, StateChange.Cause.ADMIN));

        cities.setPendingDeletion(city.id(), true);
        assertEquals(StateChange.Result.BEING_DELETED,
                cities.setState(city.id(), CityState.BLOCKED, StateChange.Cause.ADMIN));
    }

    @Test
    void ingresoSegunEstadoYCapacidad() {
        enableCitizenship();
        City city = cities.createCity("Lugo", SPAWN);
        UUID id = city.id();
        assertTrue(cities.canAcceptCitizens(id));

        citizens.put(UUID.randomUUID(), id);
        citizens.put(UUID.randomUUID(), id);
        assertFalse(cities.canAcceptCitizens(id), "Llena (capacidad 2)");

        capacity = 1; // bajar la capacidad no expulsa a nadie
        assertEquals(2, cities.countCitizens(id));
        capacity = 3;
        assertTrue(cities.canAcceptCitizens(id));

        cities.setState(id, CityState.AT_WAR, StateChange.Cause.SYSTEM);
        assertFalse(cities.canAcceptCitizens(id), "En guerra no se acepta");
        cities.setState(id, CityState.RECOVERING, StateChange.Cause.SYSTEM);
        assertTrue(cities.canAcceptCitizens(id), "En recuperación sí");
        cities.setState(id, CityState.INACTIVE, StateChange.Cause.ADMIN);
        assertFalse(cities.canAcceptCitizens(id));
    }

    @Test
    void sinCiudadaniaNadieTieneCiudad() {
        City city = cities.createCity("Lugo", SPAWN);

        assertEquals(0, cities.countCitizens(city.id()));
        assertTrue(cities.getCityByPlayer(UUID.randomUUID()).isEmpty());
    }

    @Test
    void getCityByPlayerConsultaALaCiudadania() {
        enableCitizenship();
        City city = cities.createCity("Lugo", SPAWN);
        UUID player = UUID.randomUUID();
        citizens.put(player, city.id());

        assertEquals(city, cities.getCityByPlayer(player).orElseThrow());
    }

    @Test
    void spawnYEspecializacion() {
        City city = cities.createCity("Lugo", SPAWN);
        CityLocation other = new CityLocation("world", 110, 70, -10, 0, 0); // dentro del territorio

        assertEquals(other, cities.setSpawn(city.id(), other).spawn());
        assertEquals("Minera", cities.setSpecialization(city.id(), " Minera ").specialization());
        assertTrue(cities.setSpecialization(city.id(), "").getSpecialization().isEmpty(), "Vacío la quita");
    }

    @Test
    void noSeEditaUnaCiudadEnEliminacion() {
        City city = cities.createCity("Lugo", SPAWN);
        cities.setPendingDeletion(city.id(), true);

        assertThrows(CityException.class, () -> cities.setSpawn(city.id(), SPAWN));
        assertThrows(CityException.class, () -> cities.setSpecialization(city.id(), "Minera"));
        assertFalse(cities.canAcceptCitizens(city.id()));
    }

    @Test
    void seGuardaYSeCargaTrasUnReinicio() {
        City city = cities.createCity("La Rinconada", SPAWN);
        cities.setSpecialization(city.id(), "Agrícola");
        cities.setState(city.id(), CityState.BLOCKED, StateChange.Cause.ADMIN);
        saver.shutdown();

        cities = newService();

        City loaded = cities.getCity(city.id()).orElseThrow();
        assertEquals(cities.getCityByKey("la-rinconada").orElseThrow(), loaded);
        assertEquals(CityState.BLOCKED, loaded.state());
        assertEquals("Agrícola", loaded.specialization());
        assertEquals(SPAWN, loaded.spawn());
        assertEquals(NOW, loaded.createdAt());
    }

    @Test
    void borrarLiberaLaClaveYSeGuarda() {
        City city = cities.createCity("Lugo", SPAWN);
        saver.saveNow().join();

        cities.removeCity(city.id());
        assertInstanceOf(CityDeleted.class, events.get(events.size() - 1));
        City again = cities.createCity("Lugo", SPAWN); // misma clave, en el mismo ciclo de guardado
        saver.shutdown();

        cities = newService();
        assertEquals(1, cities.getCities().size());
        assertEquals(again.id(), cities.getCityByKey("lugo").orElseThrow().id());
    }

    @Test
    void sinCambiosNoSeTocaLaBaseDeDatos() {
        assertEquals(null, cities.snapshot());
    }

    @Test
    void listaOrdenadaPorNombre() {
        cities.createCity("Vandellos", at(0));
        cities.createCity("fresno", at(1000));
        cities.createCity("La Rinconada", at(2000));

        assertEquals(List.of("fresno", "La Rinconada", "Vandellos"),
                cities.getCities().stream().map(City::name).toList());
    }

    // ---------- Territorio (paso 2.4) ----------

    @Test
    void alCrearSeCreaElTerritorioInicialYLaRegion() {
        City city = cities.createCity("Lugo", at(0));

        Territory territory = territories.getTerritory(city.id()).orElseThrow();
        assertEquals(new Territory("world", -25, 24, -25, 24), territory, "50×50 centrado en el bloque 0,0");
        assertTrue(residence.hasRegion(city.id()));
        assertEquals(city.id(), territories.getCityAt("world", 24, -25).orElseThrow());
        assertTrue(territories.getCityAt("world", 25, 0).isEmpty());
        assertTrue(territories.getCityAt("otro_mundo", 0, 0).isEmpty());
    }

    @Test
    void noSeCreaSiChocaConOtroTerritorio() {
        cities.createCity("Lugo", at(0));

        CityException e = assertThrows(CityException.class, () -> cities.createCity("Fresno", at(40)));
        assertTrue(e.getMessage().contains("Lugo"), "El mensaje nombra la ciudad con la que choca");
        assertTrue(cities.getCityByKey("fresno").isEmpty(), "No queda nada creado");
        assertTrue(territories.getCityAt("world", 0, 0).isPresent(), "Lugo sigue intacta");
    }

    @Test
    void pegadosSePermitenConDistanciaCero() {
        cities.createCity("Lugo", at(0));        // x -25..24
        cities.createCity("Fresno", at(50));     // x 25..74: lado con lado

        assertEquals(2, cities.getCities().size());
    }

    @Test
    void distanciaMinimaEntreTerritorios() {
        minDistance = 10;
        cities.createCity("Lugo", at(0));                                                // x -25..24

        assertThrows(CityException.class, () -> cities.createCity("Fresno", at(59)));   // x 34..83: 9 libres
        cities.createCity("Fresno", at(60));                                            // x 35..84: 10 libres
    }

    @Test
    void elTerritorioInicialNoPuedeSuperarElMaximoDelNivel() {
        sizeTable.set("1.width", 40); // el inicial mide 50

        assertThrows(CityException.class, () -> cities.createCity("Lugo", at(0)));
    }

    @Test
    void siResidenceFallaNoSeCreaLaCiudad() {
        PendingResidenceAdapter failing = new PendingResidenceAdapter(LOGGER) {
            @Override
            public boolean createRegion(UUID cityId, com.mineglicht.citycore.integration.residence.RegionBounds b) {
                return false;
            }
        };
        CityServiceImpl service = new CityServiceImpl(repository, new CapacityManager(() -> 20, Optional::empty),
                () -> 4, territories, failing, cityId -> 1, events::add, () -> NOW);

        assertThrows(CityException.class, () -> service.createCity("Lugo", at(0)));
        assertTrue(service.getCities().isEmpty());
        assertTrue(territories.getCityAt("world", 0, 0).isEmpty());
    }

    @Test
    void elSpawnDebeQuedarDentroDelTerritorio() {
        City city = cities.createCity("Lugo", at(0));

        assertThrows(CityException.class, () -> cities.setSpawn(city.id(), at(25)));
        assertEquals(at(24), cities.setSpawn(city.id(), at(24)).spawn());
    }

    @Test
    void elTerritorioSeGuardaYSeBorraConLaCiudad() {
        City city = cities.createCity("Lugo", at(0));
        saver.shutdown();

        cities = newService();
        assertEquals(new Territory("world", -25, 24, -25, 24), territories.getTerritory(city.id()).orElseThrow());

        cities.removeCity(city.id());
        assertTrue(territories.getTerritory(city.id()).isEmpty());
        saver.shutdown();

        cities = newService();
        assertTrue(territories.getTerritory(city.id()).isEmpty());
    }
}
