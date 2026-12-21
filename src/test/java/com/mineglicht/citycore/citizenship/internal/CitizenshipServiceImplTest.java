package com.mineglicht.citycore.citizenship.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;

import org.bukkit.event.Event;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.mineglicht.citycore.cities.api.CityState;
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

    /** Un servicio nuevo (como tras reiniciar el servidor) con lo que hay en la base de datos. */
    private CitizenshipServiceImpl reload() {
        saver.saveNow().join();
        List<CitizenshipRepository.Row> rows = database.submit(repository::loadAll).join();
        List<UUID> unlocked = database.submit(repository::loadUnlocked).join();
        CitizenshipServiceImpl reloaded = newService();
        reloaded.load(rows, unlocked);
        return reloaded;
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

        CitizenshipServiceImpl reloaded = reload();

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

    // ---------- Reasignar (administración, paso 4.4) ----------

    @Test
    void reasignarAOtraCiudad() {
        citizenship.join(ANA, lugo, "x");
        events.clear();

        assertEquals(JoinResult.OK, citizenship.reassign(ANA, fresno, "admin"));
        assertEquals(Optional.of(fresno), citizenship.getCityOf(ANA));
        assertEquals(0, citizenship.countCitizens(lugo));
        assertEquals(1, citizenship.countCitizens(fresno));

        CitizenRemoved removed = assertInstanceOf(CitizenRemoved.class, events.get(0));
        assertEquals(lugo, removed.getCityId());
        CitizenJoined joined = assertInstanceOf(CitizenJoined.class, events.get(1));
        assertEquals(fresno, joined.getCityId());
    }

    @Test
    void reasignarAUnaCiudadLlenaNoLeDejaSinCiudad() {
        cities.capacity = 1;
        citizenship.join(LUIS, fresno, "x");
        citizenship.join(ANA, lugo, "x");
        events.clear();

        assertEquals(JoinResult.CITY_FULL, citizenship.reassign(ANA, fresno, "admin"));
        assertEquals(Optional.of(lugo), citizenship.getCityOf(ANA), "Sigue en su ciudad");
        assertTrue(events.isEmpty());
    }

    @Test
    void reasignarAUnaCiudadQueNoAcepta() {
        citizenship.join(ANA, lugo, "x");
        cities.setState(fresno, CityState.AT_WAR);
        assertEquals(JoinResult.CITY_NOT_ACCEPTING, citizenship.reassign(ANA, fresno, "admin"));
        assertEquals(Optional.of(lugo), citizenship.getCityOf(ANA));
    }

    @Test
    void reasignarASuMismaCiudadNoHaceNada() {
        citizenship.join(ANA, lugo, "x");
        events.clear();
        assertEquals(JoinResult.ALREADY_CITIZEN, citizenship.reassign(ANA, lugo, "admin"));
        assertTrue(events.isEmpty());
    }

    @Test
    void reasignarAQuienNoTieneCiudadEsAsignar() {
        assertEquals(JoinResult.OK, citizenship.reassign(ANA, lugo, "admin"));
        assertEquals(Optional.of(lugo), citizenship.getCityOf(ANA));
        assertTrue(citizenship.hasHadCity(ANA), "Termina la fase inicial");

        citizenship.remove(ANA, "admin");
        assertEquals(JoinResult.OK, citizenship.reassign(ANA, fresno, "admin"), "Quien perdió su ciudad también");
    }

    @Test
    void reasignarAUnaCiudadQueNoExiste() {
        citizenship.join(ANA, lugo, "x");
        assertEquals(JoinResult.CITY_NOT_FOUND, citizenship.reassign(ANA, UUID.randomUUID(), "admin"));
        assertEquals(Optional.of(lugo), citizenship.getCityOf(ANA));
    }

    // ---------- Selección desbloqueada (paso 4.3) ----------

    @Test
    void desbloquearUnaSolaVez() {
        assertFalse(citizenship.isSelectionUnlocked(ANA));
        assertTrue(citizenship.unlockSelection(ANA));
        assertFalse(citizenship.unlockSelection(ANA), "Ya lo estaba");
        assertTrue(citizenship.isSelectionUnlocked(ANA));
    }

    @Test
    void elDesbloqueoSobreviveAUnReinicio() {
        citizenship.unlockSelection(ANA);
        citizenship.unlockSelection(LUIS);
        saver.saveNow().join();
        citizenship.unlockSelection(LUIS); // repetido: no debe dar error al guardar

        CitizenshipServiceImpl reloaded = reload();
        assertTrue(reloaded.isSelectionUnlocked(ANA));
        assertTrue(reloaded.isSelectionUnlocked(LUIS));
        assertFalse(reloaded.isSelectionUnlocked(EVA));
    }

    @Test
    void siFallaElGuardadoDelDesbloqueoSeReintenta() {
        citizenship.unlockSelection(ANA);
        assertNotNull(citizenship.snapshot());
        citizenship.onSaveFailed();
        assertNotNull(citizenship.snapshot(), "Vuelve a estar pendiente");
    }
}
