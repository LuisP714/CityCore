package com.mineglicht.citycore.core.timer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.mineglicht.citycore.core.storage.AsyncSaver;
import com.mineglicht.citycore.core.storage.DatabaseProvider;
import com.mineglicht.citycore.core.storage.MigrationRunner;

class PersistentTimerServiceTest {

    private static final Logger LOGGER = Logger.getLogger("PersistentTimerServiceTest");

    @TempDir
    Path folder;

    /** Reloj falso en nanosegundos: la prueba decide cuánto tiempo pasa. */
    private long fakeNanos;
    private DatabaseProvider database;
    private AsyncSaver saver;
    private PersistentTimerService timers;
    private final List<String> expired = new ArrayList<>();

    @BeforeEach
    void setUp() {
        database = new DatabaseProvider(folder.resolve("test.db"), LOGGER);
        database.open();
        timers = newService();
    }

    @AfterEach
    void tearDown() {
        database.close();
    }

    /** Crea el servicio como al arrancar el plugin: carga, registra la acción y el guardado. */
    private PersistentTimerService newService() {
        saver = new AsyncSaver(database, LOGGER, Runnable::run);
        PersistentTimerService service =
                new PersistentTimerService(database, new MigrationRunner(database), LOGGER, () -> fakeNanos);
        service.load();
        service.registerHandler("recovery", expired::add);
        saver.register("timers", service);
        return service;
    }

    private void advanceSeconds(long seconds) {
        fakeNanos += seconds * 1_000_000_000L;
    }

    private int savedTimers() {
        return database.submit(c -> {
            try (Statement s = c.createStatement();
                 ResultSet r = s.executeQuery("SELECT COUNT(*) FROM core_timers")) {
                r.next();
                return r.getInt(1);
            }
        }).join();
    }

    @Test
    void venceAlCumplirseLaDuracion() {
        timers.start("recovery:norte", "recovery", Duration.ofSeconds(60), true);

        advanceSeconds(59);
        timers.tick();
        assertTrue(expired.isEmpty());

        advanceSeconds(1);
        timers.tick();
        assertEquals(List.of("recovery:norte"), expired);
        assertFalse(timers.isRunning("recovery:norte"));
    }

    @Test
    void vencenEnOrden() {
        timers.start("b", "recovery", Duration.ofSeconds(20), false);
        timers.start("a", "recovery", Duration.ofSeconds(10), false);
        timers.start("c", "recovery", Duration.ofSeconds(30), false);

        advanceSeconds(30);
        timers.tick();

        assertEquals(List.of("a", "b", "c"), expired);
    }

    @Test
    void cancelarNoEjecutaLaAccion() {
        timers.start("recovery:norte", "recovery", Duration.ofSeconds(10), true);

        assertTrue(timers.cancel("recovery:norte"));
        assertFalse(timers.cancel("recovery:norte"));
        advanceSeconds(20);
        timers.tick();

        assertTrue(expired.isEmpty());
    }

    @Test
    void remainingDescuentaElTiempoPasado() {
        timers.start("recovery:norte", "recovery", Duration.ofSeconds(60), false);
        advanceSeconds(15);

        assertEquals(Duration.ofSeconds(45), timers.remaining("recovery:norte").orElseThrow());
        assertTrue(timers.remaining("no-existe").isEmpty());
    }

    @Test
    void sobreviveAUnReinicioSinContarElTiempoApagado() {
        timers.start("recovery:norte", "recovery", Duration.ofSeconds(60), true);
        advanceSeconds(20);
        saver.shutdown(); // apagado: último guardado

        // "Servidor apagado" una hora: el reloj del sistema avanza, pero el del plugin no.
        advanceSeconds(3600);
        timers = newService();

        assertEquals(Duration.ofSeconds(40), timers.remaining("recovery:norte").orElseThrow());
        advanceSeconds(40);
        timers.tick();
        assertEquals(List.of("recovery:norte"), expired);
    }

    @Test
    void losNoPersistentesNoSeGuardan() {
        timers.start("siege:norte", "recovery", Duration.ofSeconds(600), false);

        assertNull(timers.snapshot(), "Sin temporizadores persistentes no se toca la base de datos");
        saver.shutdown();
        assertEquals(0, savedTimers());

        timers = newService();
        assertFalse(timers.isRunning("siege:norte"));
    }

    @Test
    void alVencerOCancelarSeBorraDeLaBaseDeDatos() {
        timers.start("a", "recovery", Duration.ofSeconds(10), true);
        timers.start("b", "recovery", Duration.ofSeconds(100), true);
        saver.saveNow().join();
        assertEquals(2, savedTimers());

        advanceSeconds(10);
        timers.tick();
        timers.cancel("b");
        saver.saveNow().join();

        assertEquals(0, savedTimers());
        assertNull(timers.snapshot(), "Después de borrar ya no queda nada pendiente");
    }

    @Test
    void sinAccionRegistradaSeDescarta() {
        timers.start("x", "tipo-desconocido", Duration.ofSeconds(1), false);
        advanceSeconds(1);

        timers.tick(); // solo avisa en la consola

        assertFalse(timers.isRunning("x"));
    }

    @Test
    void laAccionPuedeReiniciarElMismoId() {
        timers.registerHandler("ciclo", id -> timers.start(id, "ciclo", Duration.ofSeconds(5), false));
        timers.start("ciclo:1", "ciclo", Duration.ofSeconds(5), false);

        advanceSeconds(5);
        timers.tick();

        assertTrue(timers.isRunning("ciclo:1"));
        assertEquals(Duration.ofSeconds(5), timers.remaining("ciclo:1").orElseThrow());
    }

    @Test
    void erroresClaros() {
        timers.start("a", "recovery", Duration.ofSeconds(10), false);

        assertThrows(IllegalStateException.class, () -> timers.start("a", "recovery", Duration.ofSeconds(5), false));
        assertThrows(IllegalArgumentException.class, () -> timers.start("b", "recovery", Duration.ZERO, false));
        assertThrows(IllegalStateException.class, () -> timers.registerHandler("recovery", id -> { }));
    }
}
