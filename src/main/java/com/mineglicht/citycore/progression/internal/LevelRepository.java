package com.mineglicht.citycore.progression.internal;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.mineglicht.citycore.core.storage.DatabaseProvider.SqlAction;
import com.mineglicht.citycore.core.storage.MigrationRunner;

/**
 * Tabla progression_levels: el nivel de cada ciudad. Una ciudad sin fila está
 * en el nivel inicial (1). Solo se usa desde el hilo de la base de datos.
 */
public class LevelRepository {

    public static final String MODULE_ID = "progression";

    /** Nunca modificar una migración ya publicada. */
    public static final List<SqlAction> MIGRATIONS = List.of(
            MigrationRunner.sql("CREATE TABLE progression_levels ("
                    + "city_id TEXT PRIMARY KEY, "
                    + "level INTEGER NOT NULL CHECK (level >= 1))"));

    /** Todos los niveles (pocas ciudades: se cargan al arrancar). */
    public Map<UUID, Integer> loadAll(Connection connection) throws SQLException {
        Map<UUID, Integer> result = new HashMap<>();
        try (Statement s = connection.createStatement();
             ResultSet r = s.executeQuery("SELECT city_id, level FROM progression_levels")) {
            while (r.next()) {
                result.put(UUID.fromString(r.getString(1)), r.getInt(2));
            }
        }
        return result;
    }

    /** Inserta o actualiza niveles. */
    public void saveAll(Connection connection, Map<UUID, Integer> levels) throws SQLException {
        if (levels.isEmpty()) {
            return;
        }
        try (PreparedStatement s = connection.prepareStatement(
                "INSERT INTO progression_levels (city_id, level) VALUES (?, ?) "
                        + "ON CONFLICT(city_id) DO UPDATE SET level = excluded.level")) {
            for (Map.Entry<UUID, Integer> entry : levels.entrySet()) {
                s.setString(1, entry.getKey().toString());
                s.setInt(2, entry.getValue());
                s.addBatch();
            }
            s.executeBatch();
        }
    }

    /** Borra los niveles de ciudades eliminadas. */
    public void deleteAll(Connection connection, Collection<UUID> cityIds) throws SQLException {
        if (cityIds.isEmpty()) {
            return;
        }
        try (PreparedStatement s = connection.prepareStatement("DELETE FROM progression_levels WHERE city_id = ?")) {
            for (UUID id : cityIds) {
                s.setString(1, id.toString());
                s.addBatch();
            }
            s.executeBatch();
        }
    }
}
