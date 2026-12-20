package com.mineglicht.citycore.cities.territory.internal;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.mineglicht.citycore.cities.territory.api.Territory;
import com.mineglicht.citycore.core.storage.DatabaseProvider.SqlAction;
import com.mineglicht.citycore.core.storage.MigrationRunner;
import com.mineglicht.citycore.core.storage.Repository;

/** Tabla territories. Solo se usa desde el hilo de la base de datos. */
public class TerritoryRepository implements Repository<TerritoryRepository.Row> {

    /** Una fila: el territorio de una ciudad. */
    public record Row(UUID cityId, Territory territory) {
    }

    /** Versionado propio, separado del de la tabla cities. */
    public static final String MODULE_ID = "cities.territory";

    /**
     * Nunca modificar una migración ya publicada.
     * ON DELETE CASCADE: si se borra la fila de la ciudad, se borra su territorio.
     */
    public static final List<SqlAction> MIGRATIONS = List.of(
            MigrationRunner.sql("CREATE TABLE territories ("
                    + "city_id TEXT PRIMARY KEY REFERENCES cities(id) ON DELETE CASCADE, "
                    + "world TEXT NOT NULL, "
                    + "min_x INTEGER NOT NULL, max_x INTEGER NOT NULL, "
                    + "min_z INTEGER NOT NULL, max_z INTEGER NOT NULL)"));

    @Override
    public List<Row> loadAll(Connection connection) throws SQLException {
        List<Row> rows = new ArrayList<>();
        try (PreparedStatement s = connection.prepareStatement(
                "SELECT city_id, world, min_x, max_x, min_z, max_z FROM territories");
             ResultSet r = s.executeQuery()) {
            while (r.next()) {
                rows.add(new Row(UUID.fromString(r.getString(1)),
                        new Territory(r.getString(2), r.getInt(3), r.getInt(4), r.getInt(5), r.getInt(6))));
            }
        }
        return rows;
    }

    @Override
    public void saveAll(Connection connection, Collection<Row> rows) throws SQLException {
        try (PreparedStatement s = connection.prepareStatement(
                "INSERT INTO territories (city_id, world, min_x, max_x, min_z, max_z) VALUES (?, ?, ?, ?, ?, ?) "
                        + "ON CONFLICT(city_id) DO UPDATE SET world = excluded.world, min_x = excluded.min_x, "
                        + "max_x = excluded.max_x, min_z = excluded.min_z, max_z = excluded.max_z")) {
            for (Row row : rows) {
                Territory t = row.territory();
                s.setString(1, row.cityId().toString());
                s.setString(2, t.world());
                s.setInt(3, t.minX());
                s.setInt(4, t.maxX());
                s.setInt(5, t.minZ());
                s.setInt(6, t.maxZ());
                s.addBatch();
            }
            s.executeBatch();
        }
    }

    public void deleteAll(Connection connection, Collection<UUID> cityIds) throws SQLException {
        try (PreparedStatement s = connection.prepareStatement("DELETE FROM territories WHERE city_id = ?")) {
            for (UUID id : cityIds) {
                s.setString(1, id.toString());
                s.addBatch();
            }
            s.executeBatch();
        }
    }
}
