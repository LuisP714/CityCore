package com.mineglicht.citycore.core.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.nio.file.Path;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.mineglicht.citycore.core.storage.AsyncSaver;
import com.mineglicht.citycore.core.storage.DatabaseProvider;
import com.mineglicht.citycore.core.storage.MigrationRunner;

class AuditLogTest {

    private static final Logger LOGGER = Logger.getLogger("AuditLogTest");

    @TempDir
    Path folder;

    private DatabaseProvider database;
    private AsyncSaver saver;
    private AuditLog audit;
    private long fakeTime = 1_000;

    @BeforeEach
    void setUp() {
        database = new DatabaseProvider(folder.resolve("test.db"), LOGGER);
        database.open();
        saver = new AsyncSaver(database, LOGGER, Runnable::run);
        audit = new AuditLog(new MigrationRunner(database), LOGGER, () -> fakeTime);
        audit.load();
        saver.register("audit", audit);
    }

    @AfterEach
    void tearDown() {
        database.close();
    }

    /** Filas de core_audit como "actor|uuid|acción|detalles|hora", en orden de inserción. */
    private List<String> rows() {
        return database.submit(c -> {
            List<String> rows = new ArrayList<>();
            try (Statement s = c.createStatement();
                 ResultSet r = s.executeQuery(
                         "SELECT actor_name, actor_uuid, action, details, time FROM core_audit ORDER BY id")) {
                while (r.next()) {
                    rows.add(r.getString(1) + "|" + r.getString(2) + "|" + r.getString(3) + "|"
                            + r.getString(4) + "|" + r.getLong(5));
                }
            }
            return rows;
        }).join();
    }

    @Test
    void guardaLasEntradasEnLote() {
        UUID id = UUID.fromString("00000000-0000-0000-0000-000000000001");
        audit.record("Luis", id, "city.delete", "ciudad=norte");
        fakeTime = 2_000;
        audit.record("CONSOLA", null, "config.reload", "");

        saver.saveNow().join();

        assertEquals(List.of(
                "Luis|" + id + "|city.delete|ciudad=norte|1000",
                "CONSOLA|null|config.reload||2000"), rows());
    }

    @Test
    void sinEntradasNoSeTocaLaBaseDeDatos() {
        assertNull(audit.snapshot());
    }

    @Test
    void cadaEntradaSeGuardaUnaSolaVez() {
        audit.record("Luis", null, "a", "");
        saver.saveNow().join();
        audit.record("Luis", null, "b", "");
        saver.saveNow().join();

        assertEquals(2, rows().size());
    }

    @Test
    void siFallaSeReintentaManteniendoElOrden() {
        audit.record("Luis", null, "primera", "");
        audit.snapshot(); // se toma la copia, pero la escritura "falla" y no se ejecuta
        audit.record("Luis", null, "segunda", "");

        audit.onSaveFailed(); // lo que haría AsyncSaver tras el fallo
        saver.saveNow().join();

        assertEquals(List.of("Luis|null|primera||1000", "Luis|null|segunda||1000"), rows());
        assertNull(audit.snapshot(), "Ya no queda nada pendiente");
    }
}
