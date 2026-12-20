package com.mineglicht.citycore.cities.internal;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.mineglicht.citycore.cities.api.City;
import com.mineglicht.citycore.cities.api.CityLocation;
import com.mineglicht.citycore.cities.api.CityState;
import com.mineglicht.citycore.core.storage.DatabaseProvider.SqlAction;
import com.mineglicht.citycore.core.storage.MigrationRunner;
import com.mineglicht.citycore.core.storage.Repository;

/** Tabla cities. Solo se usa desde el hilo de la base de datos. */
public class CityRepository implements Repository<City> {

    static final String MODULE_ID = "cities";

    /** Migraciones de la tabla de ciudades. Nunca modificar una ya publicada. */
    static final List<SqlAction> MIGRATIONS = List.of(
            MigrationRunner.sql("CREATE TABLE cities ("
                    + "id TEXT PRIMARY KEY, "
                    + "name TEXT NOT NULL, "
                    + "key TEXT NOT NULL UNIQUE, "
                    + "created_at INTEGER NOT NULL, "      // milisegundos desde 1970
                    + "state TEXT NOT NULL, "              // nombre del enum CityState
                    + "spawn_world TEXT NOT NULL, "
                    + "spawn_x REAL NOT NULL, spawn_y REAL NOT NULL, spawn_z REAL NOT NULL, "
                    + "spawn_yaw REAL NOT NULL, spawn_pitch REAL NOT NULL, "
                    + "specialization TEXT, "
                    + "pending_deletion INTEGER NOT NULL)"));

    @Override
    public List<City> loadAll(Connection connection) throws SQLException {
        List<City> cities = new ArrayList<>();
        try (PreparedStatement s = connection.prepareStatement(
                "SELECT id, name, key, created_at, state, spawn_world, spawn_x, spawn_y, spawn_z, "
                        + "spawn_yaw, spawn_pitch, specialization, pending_deletion FROM cities");
             ResultSet r = s.executeQuery()) {
            while (r.next()) {
                CityLocation spawn = new CityLocation(r.getString(6), r.getDouble(7), r.getDouble(8),
                        r.getDouble(9), r.getFloat(10), r.getFloat(11));
                cities.add(new City(UUID.fromString(r.getString(1)), r.getString(2), r.getString(3),
                        Instant.ofEpochMilli(r.getLong(4)), CityState.valueOf(r.getString(5)), spawn,
                        r.getString(12), r.getInt(13) != 0));
            }
        }
        return cities;
    }

    /**
     * Inserta o actualiza. Se usa ON CONFLICT ... DO UPDATE y no INSERT OR REPLACE:
     * REPLACE borra la fila y la vuelve a crear, lo que borraría en cascada los
     * datos de otras tablas que apunten a la ciudad (territorio, paso 2.4).
     */
    @Override
    public void saveAll(Connection connection, Collection<City> cities) throws SQLException {
        try (PreparedStatement s = connection.prepareStatement(
                "INSERT INTO cities (id, name, key, created_at, state, spawn_world, spawn_x, spawn_y, spawn_z, "
                        + "spawn_yaw, spawn_pitch, specialization, pending_deletion) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) "
                        + "ON CONFLICT(id) DO UPDATE SET name = excluded.name, key = excluded.key, "
                        + "state = excluded.state, spawn_world = excluded.spawn_world, "
                        + "spawn_x = excluded.spawn_x, spawn_y = excluded.spawn_y, spawn_z = excluded.spawn_z, "
                        + "spawn_yaw = excluded.spawn_yaw, spawn_pitch = excluded.spawn_pitch, "
                        + "specialization = excluded.specialization, pending_deletion = excluded.pending_deletion")) {
            for (City city : cities) {
                s.setString(1, city.id().toString());
                s.setString(2, city.name());
                s.setString(3, city.key());
                s.setLong(4, city.createdAt().toEpochMilli());
                s.setString(5, city.state().name());
                s.setString(6, city.spawn().world());
                s.setDouble(7, city.spawn().x());
                s.setDouble(8, city.spawn().y());
                s.setDouble(9, city.spawn().z());
                s.setFloat(10, city.spawn().yaw());
                s.setFloat(11, city.spawn().pitch());
                if (city.specialization() == null) {
                    s.setNull(12, Types.VARCHAR);
                } else {
                    s.setString(12, city.specialization());
                }
                s.setInt(13, city.pendingDeletion() ? 1 : 0);
                s.addBatch();
            }
            s.executeBatch();
        }
    }

    public void deleteAll(Connection connection, Collection<UUID> ids) throws SQLException {
        try (PreparedStatement s = connection.prepareStatement("DELETE FROM cities WHERE id = ?")) {
            for (UUID id : ids) {
                s.setString(1, id.toString());
                s.addBatch();
            }
            s.executeBatch();
        }
    }
}
