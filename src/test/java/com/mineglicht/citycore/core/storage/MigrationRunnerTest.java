package com.mineglicht.citycore.core.storage;

import static com.mineglicht.citycore.core.storage.MigrationRunner.sql;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.List;
import java.util.concurrent.CompletionException;
import java.util.logging.Logger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.mineglicht.citycore.core.storage.DatabaseProvider.SqlAction;

class MigrationRunnerTest {

    @TempDir
    Path folder;

    private DatabaseProvider database;
    private MigrationRunner migrations;

    private static final SqlAction V1 = sql("CREATE TABLE city (id TEXT PRIMARY KEY)");
    private static final SqlAction V2 = sql("ALTER TABLE city ADD COLUMN name TEXT");

    @BeforeEach
    void setUp() {
        database = new DatabaseProvider(folder.resolve("test.db"), Logger.getLogger("MigrationRunnerTest"));
        database.open();
        migrations = new MigrationRunner(database);
    }

    @AfterEach
    void tearDown() {
        database.close();
    }

    private boolean columnExists(String table, String column) {
        return database.submit(c -> {
            try (Statement s = c.createStatement(); ResultSet r = s.executeQuery("PRAGMA table_info(" + table + ")")) {
                while (r.next()) {
                    if (r.getString("name").equals(column)) {
                        return true;
                    }
                }
                return false;
            }
        }).join();
    }

    @Test
    void aplicaLasMigracionesEnOrden() {
        int version = migrations.migrate("cities", List.of(V1, V2)).join();

        assertEquals(2, version);
        assertTrue(columnExists("city", "name"));
    }

    @Test
    void noRepiteLasYaAplicadas() {
        migrations.migrate("cities", List.of(V1, V2)).join();

        // Si se repitieran, CREATE TABLE y ADD COLUMN fallarían por duplicados.
        assertEquals(2, migrations.migrate("cities", List.of(V1, V2)).join());
    }

    @Test
    void soloAplicaLasNuevas() {
        migrations.migrate("cities", List.of(V1)).join();
        assertFalse(columnExists("city", "name"));

        migrations.migrate("cities", List.of(V1, V2)).join();

        assertTrue(columnExists("city", "name"));
    }

    @Test
    void migracionFallidaSeDeshaceYNoSubeLaVersion() {
        SqlAction broken = sql(
                "CREATE TABLE temporal (id INTEGER)",
                "ESTO NO ES SQL");

        CompletionException e = assertThrows(CompletionException.class,
                () -> migrations.migrate("cities", List.of(V1, broken)).join());

        assertTrue(e.getCause().getMessage().startsWith("Falló la migración 2 del módulo 'cities'"));
        assertFalse(columnExists("temporal", "id"), "La tabla de la migración fallida no debe quedar");
        // La versión quedó en 1: al corregir la migración, se aplica solo la 2.
        assertEquals(2, migrations.migrate("cities", List.of(V1, V2)).join());
    }

    @Test
    void cadaModuloTieneSuPropiaVersion() {
        migrations.migrate("cities", List.of(V1, V2)).join();

        int jpVersion = migrations.migrate("jp", List.of(sql("CREATE TABLE jp_balance (uuid TEXT)"))).join();

        assertEquals(1, jpVersion);
    }

    @Test
    void baseDeDatosMasNuevaQueElPluginDaError() {
        migrations.migrate("cities", List.of(V1, V2)).join();

        CompletionException e = assertThrows(CompletionException.class,
                () -> migrations.migrate("cities", List.of(V1)).join());

        assertTrue(e.getCause().getMessage().contains("más nueva que la del plugin"));
    }
}
