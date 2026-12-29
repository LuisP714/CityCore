package com.mineglicht.citycore.security.internal.golem;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.mineglicht.citycore.cities.api.CityLocation;
import com.mineglicht.citycore.core.storage.AsyncSaver;
import com.mineglicht.citycore.core.storage.DatabaseProvider;
import com.mineglicht.citycore.core.storage.MigrationRunner;
import com.mineglicht.citycore.security.internal.golem.GolemRepository.Row;

/** Lo que se puede probar sin servidor: qué falta crear, guardar, cargar y eliminar. */
class GolemManagerTest {

    private static final Logger LOGGER = Logger.getLogger("GolemManagerTest");
    private static final UUID LUGO = UUID.randomUUID();
    private static final UUID FRESNO = UUID.randomUUID();

    @TempDir
    Path folder;

    private DatabaseProvider database;
    private final GolemRepository repository = new GolemRepository();
    private GolemManager golems;
    private AsyncSaver saver;

    @BeforeEach
    void setUp() {
        database = new DatabaseProvider(folder.resolve("test.db"), LOGGER);
        database.open();
        new MigrationRunner(database).migrate(GolemRepository.MODULE_ID, GolemRepository.MIGRATIONS).join();
        golems = newManager();
    }

    @AfterEach
    void tearDown() {
        database.close();
    }

    /** Sin fábrica ni servidor: solo los datos. */
    private GolemManager newManager() {
        GolemManager manager = new GolemManager(repository, null, null, null, LOGGER,
                cityId -> new GolemLevels.Stats(200, 2, 80), () -> 6, () -> 16);
        saver = new AsyncSaver(database, LOGGER, Runnable::run);
        saver.register("security", manager);
        return manager;
    }

    /** Un manager nuevo (como tras reiniciar el servidor) con lo que hay en la base de datos. */
    private GolemManager reload() {
        saver.saveNow().join();
        List<Row> rows = database.submit(repository::loadAll).join();
        GolemManager reloaded = newManager();
        reloaded.load(rows);
        return reloaded;
    }

    private static Row row(UUID city, int slot, UUID entity) {
        return new Row(city, slot, entity, new CityLocation("world", 10.5, 64, -3.5, 0, 0));
    }

    @Test
    void unaCiudadNuevaNecesitaElPrincipalYLosSecundarios() {
        assertEquals(List.of(0, 1, 2), GolemManager.missingSlots(Set.of(), 2));
    }

    @Test
    void soloFaltanLosQueNoEstan() {
        assertEquals(List.of(2), GolemManager.missingSlots(Set.of(0, 1), 2));
        assertEquals(List.of(), GolemManager.missingSlots(Set.of(0, 1, 2), 2));
    }

    @Test
    void bajarLaCantidadNoPideBorrarNada() {
        assertEquals(List.of(), GolemManager.missingSlots(Set.of(0, 1, 2, 3), 1));
    }

    @Test
    void alRecolocarElPrincipalVaAlCentroYLosSecundariosEnCirculo() {
        var homes = GolemManager.layout(100, 200, List.of(1, 2), 6);

        assertEquals(new GolemFactory.Point(100, 200), homes.get(GolemFactory.MAIN_SLOT));
        assertEquals(106, homes.get(1).x(), 1e-9); // este
        assertEquals(94, homes.get(2).x(), 1e-9);  // oeste
        assertEquals(3, homes.size());
    }

    @Test
    void alRecolocarSeRespetanLosNumerosQueHay() {
        var homes = GolemManager.layout(0, 0, List.of(1, 2, 3, 4), 6);

        assertEquals(Set.of(0, 1, 2, 3, 4), homes.keySet()); // también los que sobran si bajó secondary-count
    }

    @Test
    void seGuardaYSeVuelveACargar() {
        UUID entity = UUID.randomUUID();
        golems.set(row(LUGO, 0, entity));
        golems.set(row(LUGO, 1, null)); // muerto, pendiente de reaparecer

        GolemManager reloaded = reload();

        assertEquals(Set.of(0, 1), reloaded.slotsOf(LUGO));
        assertEquals(entity, reloaded.get(LUGO, 0).orElseThrow().entityId());
        assertNull(reloaded.get(LUGO, 1).orElseThrow().entityId());
        assertEquals(new CityLocation("world", 10.5, 64, -3.5, 0, 0), reloaded.get(LUGO, 0).orElseThrow().home());
    }

    @Test
    void cambiarLaEntidadActualizaLaFila() {
        golems.set(row(LUGO, 0, UUID.randomUUID()));
        saver.saveNow().join();
        UUID respawned = UUID.randomUUID();
        golems.set(row(LUGO, 0, respawned));

        assertEquals(respawned, reload().get(LUGO, 0).orElseThrow().entityId());
    }

    @Test
    void eliminarLaCiudadBorraSusGolemsYQuitaSusEntidades() {
        UUID main = UUID.randomUUID();
        UUID secondary = UUID.randomUUID();
        golems.set(row(LUGO, 0, main));
        golems.set(row(LUGO, 1, secondary));
        golems.set(row(LUGO, 2, null));
        golems.set(row(FRESNO, 0, UUID.randomUUID()));
        saver.saveNow().join();

        List<UUID> removed = new ArrayList<>();
        // Solo se usan remove y has: el resto de piezas no hace falta.
        GolemLevelManager levels = new GolemLevelManager(new GolemLevelRepository(), null, null,
                cityId -> 1, level -> OptionalLong.empty(), null, LOGGER);
        GolemDataParticipant participant = new GolemDataParticipant(golems, levels, removed::add, cityId -> { });
        assertFalse(participant.verify(LUGO).join());
        participant.deleteCityData(LUGO).join();

        assertEquals(Set.of(main, secondary), Set.copyOf(removed));
        assertTrue(participant.verify(LUGO).join());
        GolemManager reloaded = reload();
        assertEquals(0, reloaded.count(LUGO));
        assertEquals(1, reloaded.count(FRESNO)); // las demás ciudades no se tocan
    }

    @Test
    void alCambiarLaVidaMaximaSeConservaLaProporcion() {
        assertEquals(150, GolemManager.scaledHealth(100, 200, 300), 1e-9, "50 % de 200 → 50 % de 300");
        assertEquals(300, GolemManager.scaledHealth(200, 200, 300), 1e-9, "Lleno sigue lleno");
        assertEquals(80, GolemManager.scaledHealth(100, 100, 80), 1e-9, "Al bajar, también lleno");
        assertEquals(40, GolemManager.scaledHealth(60, 120, 80), 1e-9);
    }

    @Test
    void siFallaElGuardadoSeReintenta() {
        golems.set(row(LUGO, 0, UUID.randomUUID()));
        golems.snapshot(); // se "pierde": como si la escritura hubiera fallado
        golems.onSaveFailed();

        assertEquals(1, reload().count(LUGO));
    }
}
