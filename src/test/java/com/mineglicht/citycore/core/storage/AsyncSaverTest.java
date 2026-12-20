package com.mineglicht.citycore.core.storage;

import static com.mineglicht.citycore.core.storage.DatabaseProviderTest.count;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.logging.Logger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.mineglicht.citycore.core.storage.DatabaseProvider.SqlAction;

class AsyncSaverTest {

    @TempDir
    Path folder;

    private DatabaseProvider database;
    private AsyncSaver saver;

    @BeforeEach
    void setUp() {
        Logger logger = Logger.getLogger("AsyncSaverTest");
        database = new DatabaseProvider(folder.resolve("test.db"), logger);
        database.open();
        database.execute(MigrationRunner.sql("CREATE TABLE city (id TEXT PRIMARY KEY, name TEXT)")).join();
        // En las pruebas no hay servidor: el "hilo principal" ejecuta la tarea al momento.
        saver = new AsyncSaver(database, logger, Runnable::run);
    }

    @AfterEach
    void tearDown() {
        database.close();
    }

    /** Módulo de ejemplo: guarda en memoria qué ciudades cambiaron, como haría cities. */
    static class FakeCities implements AsyncSaver.SaveParticipant {
        final Map<String, String> dirty = new LinkedHashMap<>();
        int snapshots;
        boolean failWrite;
        List<String> lastSnapshot = new ArrayList<>();

        @Override
        public SqlAction snapshot() {
            snapshots++;
            if (dirty.isEmpty()) {
                return null;
            }
            Map<String, String> copy = new LinkedHashMap<>(dirty); // copia en el hilo principal
            lastSnapshot = new ArrayList<>(copy.keySet());
            dirty.clear();
            return connection -> {
                if (failWrite) {
                    throw new SQLException("disco lleno (simulado)");
                }
                try (PreparedStatement s = connection.prepareStatement(
                        "INSERT OR REPLACE INTO city (id, name) VALUES (?, ?)")) {
                    for (Map.Entry<String, String> e : copy.entrySet()) {
                        s.setString(1, e.getKey());
                        s.setString(2, e.getValue());
                        s.addBatch();
                    }
                    s.executeBatch();
                }
            };
        }

        @Override
        public void onSaveFailed() {
            lastSnapshot.forEach(id -> dirty.putIfAbsent(id, "pendiente"));
        }
    }

    private int cities() {
        return database.submit(c -> count(c, "city")).join();
    }

    @Test
    void guardaLosCambios() {
        FakeCities cities = new FakeCities();
        saver.register("cities", cities);
        cities.dirty.put("norte", "Norte");
        cities.dirty.put("sur", "Sur");

        saver.saveNow().join();

        assertEquals(2, cities());
        assertTrue(cities.dirty.isEmpty());
    }

    @Test
    void sinCambiosNoHaceNada() {
        FakeCities cities = new FakeCities();
        saver.register("cities", cities);

        CompletableFuture<Void> result = saver.saveNow();

        assertTrue(result.isDone(), "Sin cambios termina al momento, sin usar la base de datos");
        assertEquals(1, cities.snapshots);
    }

    @Test
    void siFallaLaEscrituraLosDatosVuelvenAPendientes() {
        FakeCities cities = new FakeCities();
        saver.register("cities", cities);
        cities.dirty.put("norte", "Norte");
        cities.failWrite = true;

        saver.saveNow().join();

        assertEquals(0, cities());
        assertTrue(cities.dirty.containsKey("norte"), "Debe reintentarse en el próximo ciclo");
    }

    @Test
    void noSolapaGuardados() throws InterruptedException {
        FakeCities cities = new FakeCities();
        saver.register("cities", cities);
        // Bloqueamos el hilo de la base de datos para simular un guardado lento.
        CountDownLatch release = new CountDownLatch(1);
        saver.register("lento", () -> connection -> {
            try {
                release.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });

        CompletableFuture<Void> first = saver.saveNow();
        cities.dirty.put("norte", "Norte");
        CompletableFuture<Void> second = saver.saveNow();

        assertSame(first, second, "El segundo ciclo se salta mientras el primero sigue escribiendo");
        assertTrue(cities.dirty.containsKey("norte"), "El cambio queda pendiente para el próximo ciclo");
        release.countDown();
        first.join();
    }

    @Test
    void shutdownHaceElUltimoGuardado() {
        FakeCities cities = new FakeCities();
        saver.register("cities", cities);
        cities.dirty.put("norte", "Norte");

        saver.shutdown();

        assertEquals(1, cities());
    }

    @Test
    void nombreRepetidoSeRechaza() {
        saver.register("cities", new FakeCities());

        assertThrows(IllegalStateException.class, () -> saver.register("cities", new FakeCities()));
    }
}
