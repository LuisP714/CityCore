package com.mineglicht.citycore.core.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.concurrent.CompletionException;
import java.util.logging.Logger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DatabaseProviderTest {

    @TempDir
    Path folder;

    private DatabaseProvider database;

    @BeforeEach
    void setUp() {
        database = new DatabaseProvider(folder.resolve("test.db"), Logger.getLogger("DatabaseProviderTest"));
        database.open();
    }

    @AfterEach
    void tearDown() {
        database.close();
    }

    static int count(Connection connection, String table) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("SELECT COUNT(*) FROM " + table)) {
            return result.getInt(1);
        }
    }

    @Test
    void creaElArchivo() {
        assertTrue(Files.exists(folder.resolve("test.db")));
    }

    @Test
    void lasTareasCorrenEnElHiloDeLaBaseDeDatos() {
        String thread = database.submit(c -> Thread.currentThread().getName()).join();

        assertEquals(DatabaseProvider.THREAD_NAME, thread);
    }

    @Test
    void guardaYLeeDatos() {
        database.execute(MigrationRunner.sql(
                "CREATE TABLE t (id INTEGER)",
                "INSERT INTO t VALUES (1), (2)")).join();

        assertEquals(2, database.submit(c -> count(c, "t")).join());
    }

    @Test
    void transaccionFallidaNoDejaCambiosAMedias() {
        database.execute(MigrationRunner.sql("CREATE TABLE t (id INTEGER)")).join();

        CompletionException e = assertThrows(CompletionException.class, () -> database.execute(c ->
                DatabaseProvider.inTransaction(c, tx -> {
                    MigrationRunner.sql("INSERT INTO t VALUES (1)").run(tx);
                    throw new SQLException("fallo simulado");
                })).join());

        assertInstanceOf(SQLException.class, e.getCause());
        assertEquals(0, database.submit(c -> count(c, "t")).join(), "El INSERT debe haberse deshecho");
    }

    @Test
    void usaModoWal() {
        String mode = database.submit(c -> {
            try (Statement s = c.createStatement(); ResultSet r = s.executeQuery("PRAGMA journal_mode")) {
                return r.getString(1);
            }
        }).join();

        assertEquals("wal", mode);
    }

    @Test
    void trasCerrarRechazaTareas() {
        database.close();

        CompletionException e = assertThrows(CompletionException.class,
                () -> database.submit(c -> 1).join());
        assertInstanceOf(IllegalStateException.class, e.getCause());
    }
}
