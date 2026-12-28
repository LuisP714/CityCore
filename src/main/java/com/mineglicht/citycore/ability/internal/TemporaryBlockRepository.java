package com.mineglicht.citycore.ability.internal;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.mineglicht.citycore.core.storage.DatabaseProvider.SqlAction;
import com.mineglicht.citycore.core.storage.MigrationRunner;

/**
 * Tabla ability_temp_blocks: los bloques temporales que hay puestos ahora y lo que
 * había antes. Solo sirve para limpiarlos al arrancar si el servidor se apagó (o
 * se cayó) con alguno puesto. Solo hilo de la base de datos.
 */
public class TemporaryBlockRepository {

    /** Un bloque temporal: dónde está y qué había antes (BlockData como texto). */
    public record Row(UUID world, int x, int y, int z, String original) {
    }

    public static final String MODULE_ID = "ability";

    /** Nunca modificar una migración ya publicada. */
    public static final List<SqlAction> MIGRATIONS = List.of(
            MigrationRunner.sql("CREATE TABLE ability_temp_blocks ("
                    + "world TEXT NOT NULL, x INTEGER NOT NULL, y INTEGER NOT NULL, z INTEGER NOT NULL, "
                    + "original TEXT NOT NULL, PRIMARY KEY (world, x, y, z))"));

    public List<Row> loadAll(Connection connection) throws SQLException {
        List<Row> result = new ArrayList<>();
        try (Statement s = connection.createStatement();
             ResultSet r = s.executeQuery("SELECT world, x, y, z, original FROM ability_temp_blocks")) {
            while (r.next()) {
                result.add(new Row(UUID.fromString(r.getString(1)), r.getInt(2), r.getInt(3), r.getInt(4),
                        r.getString(5)));
            }
        }
        return result;
    }

    public void insertAll(Connection connection, Collection<Row> rows) throws SQLException {
        if (rows.isEmpty()) {
            return;
        }
        try (PreparedStatement s = connection.prepareStatement(
                "INSERT OR REPLACE INTO ability_temp_blocks (world, x, y, z, original) VALUES (?, ?, ?, ?, ?)")) {
            for (Row row : rows) {
                s.setString(1, row.world().toString());
                s.setInt(2, row.x());
                s.setInt(3, row.y());
                s.setInt(4, row.z());
                s.setString(5, row.original());
                s.addBatch();
            }
            s.executeBatch();
        }
    }

    public void deleteAll(Connection connection, Collection<Row> rows) throws SQLException {
        if (rows.isEmpty()) {
            return;
        }
        try (PreparedStatement s = connection.prepareStatement(
                "DELETE FROM ability_temp_blocks WHERE world = ? AND x = ? AND y = ? AND z = ?")) {
            for (Row row : rows) {
                s.setString(1, row.world().toString());
                s.setInt(2, row.x());
                s.setInt(3, row.y());
                s.setInt(4, row.z());
                s.addBatch();
            }
            s.executeBatch();
        }
    }
}
