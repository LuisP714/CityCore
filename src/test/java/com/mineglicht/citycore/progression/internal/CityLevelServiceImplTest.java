package com.mineglicht.citycore.progression.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.mineglicht.citycore.core.storage.AsyncSaver;
import com.mineglicht.citycore.core.storage.DatabaseProvider;
import com.mineglicht.citycore.core.storage.MigrationRunner;

class CityLevelServiceImplTest {

    private static final Logger LOGGER = Logger.getLogger("CityLevelServiceImplTest");
    private static final UUID LUGO = UUID.randomUUID();

    @TempDir
    Path folder;

    private DatabaseProvider database;
    private final LevelRepository repository = new LevelRepository();
    private CityLevelServiceImpl levels;
    private AsyncSaver saver;

    @BeforeEach
    void setUp() {
        database = new DatabaseProvider(folder.resolve("test.db"), LOGGER);
        database.open();
        new MigrationRunner(database).migrate(LevelRepository.MODULE_ID, LevelRepository.MIGRATIONS).join();
        levels = new CityLevelServiceImpl(repository, LevelRequirementsTest.requirements(LevelRequirementsTest.LEVELS, 14));
        saver = new AsyncSaver(database, LOGGER, Runnable::run);
        saver.register("progression", levels);
    }

    @AfterEach
    void tearDown() {
        database.close();
    }

    private Map<UUID, Integer> stored() {
        return database.submit(repository::loadAll).join();
    }

    @Test
    void guardaYCargaLosNiveles() {
        assertEquals(1, levels.setLevel(LUGO, 2));
        saver.saveNow().join();
        assertEquals(Map.of(LUGO, 2), stored());

        CityLevelServiceImpl reloaded = new CityLevelServiceImpl(repository, LevelRequirementsTest.requirements(LevelRequirementsTest.LEVELS, 14));
        reloaded.load(stored());
        assertEquals(2, reloaded.getLevel(LUGO));
    }

    @Test
    void alEliminarLaCiudadSeBorraSuFila() {
        levels.setLevel(LUGO, 3);
        saver.saveNow().join();
        ProgressionDataParticipant participant = new ProgressionDataParticipant(levels);

        participant.deleteCityData(LUGO).join();
        assertTrue(participant.verify(LUGO).join());
        assertEquals(1, levels.getLevel(LUGO), "Sin dato vuelve al nivel inicial");
        saver.saveNow().join();
        assertTrue(stored().isEmpty());
    }

    @Test
    void elNivelMaximoDelGolemSigueAlDeLaCiudad() {
        assertEquals(1, levels.getMaxGolemLevel(LUGO));
        levels.setLevel(LUGO, 3);
        assertEquals(3, levels.getMaxGolemLevel(LUGO));
    }

    @Test
    void sinCambiosNoSeEscribeNada() {
        assertEquals(null, levels.snapshot());
    }

    @Test
    void siFallaElGuardadoVuelveAQuedarPendiente() {
        levels.setLevel(LUGO, 2);
        levels.snapshot(); // la escritura "falla"
        levels.onSaveFailed();
        saver.saveNow().join();
        assertEquals(Map.of(LUGO, 2), stored());
        assertFalse(levels.snapshot() != null, "Ya está guardado");
    }
}
