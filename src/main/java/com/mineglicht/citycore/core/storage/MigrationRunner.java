package com.mineglicht.citycore.core.storage;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import com.mineglicht.citycore.core.storage.DatabaseProvider.SqlAction;

/**
 * Versiona las tablas de cada módulo.
 *
 * Cada módulo tiene su lista de migraciones: la posición 0 es la versión 1,
 * la posición 1 la versión 2, etc. La tabla schema_version guarda qué versión
 * tiene ya cada módulo, así que al arrancar solo se aplican las que faltan.
 *
 * Reglas para los módulos: una migración ya publicada nunca se modifica;
 * los cambios nuevos se añaden al final de la lista.
 */
public class MigrationRunner {

    private final DatabaseProvider database;

    public MigrationRunner(DatabaseProvider database) {
        this.database = database;
    }

    /** Atajo para migraciones que son solo sentencias SQL. */
    public static SqlAction sql(String... statements) {
        return connection -> {
            try (Statement statement = connection.createStatement()) {
                for (String sql : statements) {
                    statement.execute(sql);
                }
            }
        };
    }

    /**
     * Aplica las migraciones pendientes del módulo, cada una en su propia
     * transacción. Devuelve la versión final del módulo.
     */
    public CompletableFuture<Integer> migrate(String moduleId, List<SqlAction> migrations) {
        return database.submit(connection -> {
            createVersionTable(connection);
            int current = readVersion(connection, moduleId);
            if (current > migrations.size()) {
                throw new IllegalStateException("La base de datos del módulo '" + moduleId + "' está en la versión "
                        + current + ", más nueva que la del plugin (" + migrations.size()
                        + "). ¿Se instaló una versión anterior de CityCore?");
            }
            for (int version = current + 1; version <= migrations.size(); version++) {
                SqlAction migration = migrations.get(version - 1);
                int newVersion = version;
                try {
                    // Si la migración falla, se deshace entera y la versión no sube.
                    DatabaseProvider.inTransaction(connection, c -> {
                        migration.run(c);
                        writeVersion(c, moduleId, newVersion);
                    });
                } catch (SQLException | RuntimeException e) {
                    throw new IllegalStateException("Falló la migración " + version + " del módulo '"
                            + moduleId + "': " + e.getMessage(), e);
                }
            }
            return migrations.size();
        });
    }

    private static void createVersionTable(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE IF NOT EXISTS schema_version ("
                    + "module TEXT PRIMARY KEY, version INTEGER NOT NULL)");
        }
    }

    private static int readVersion(Connection connection, String moduleId) throws SQLException {
        try (PreparedStatement statement =
                     connection.prepareStatement("SELECT version FROM schema_version WHERE module = ?")) {
            statement.setString(1, moduleId);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? result.getInt(1) : 0;
            }
        }
    }

    private static void writeVersion(Connection connection, String moduleId, int version) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO schema_version (module, version) VALUES (?, ?) "
                        + "ON CONFLICT(module) DO UPDATE SET version = excluded.version")) {
            statement.setString(1, moduleId);
            statement.setInt(2, version);
            statement.executeUpdate();
        }
    }
}
