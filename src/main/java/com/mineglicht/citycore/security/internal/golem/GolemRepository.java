package com.mineglicht.citycore.security.internal.golem;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.mineglicht.citycore.cities.api.CityLocation;
import com.mineglicht.citycore.core.storage.DatabaseProvider.SqlAction;
import com.mineglicht.citycore.core.storage.MigrationRunner;
import com.mineglicht.citycore.core.storage.Repository;

/**
 * Tabla security_golems. Solo se usa desde el hilo de la base de datos.
 *
 * Una fila por Gólem de cada ciudad: número 0 = principal, 1 en adelante =
 * secundarios. Guarda su sitio (home), al que vuelve con la correa y donde
 * reaparece, y el id de la entidad que lo representa ahora (NULL si está muerto
 * y pendiente de reaparecer).
 *
 * city_id no es una clave foránea a cities: esa tabla es de otro módulo; al
 * eliminar una ciudad las filas se borran con GolemDataParticipant.
 */
public class GolemRepository implements Repository<GolemRepository.Row> {

    /** Identifica un Gólem: su ciudad y su número. */
    public record Key(UUID cityId, int slot) {
    }

    /**
     * Una fila.
     *
     * @param entityId entidad actual, o null si está muerto y pendiente de reaparecer
     * @param home     su sitio (yaw y pitch no se guardan)
     */
    public record Row(UUID cityId, int slot, UUID entityId, CityLocation home) {

        public Key key() {
            return new Key(cityId, slot);
        }

        public Row withEntity(UUID newEntityId) {
            return new Row(cityId, slot, newEntityId, home);
        }
    }

    public static final String MODULE_ID = "security";

    /**
     * Migraciones de todo el módulo security, en orden. Nunca modificar una ya publicada.
     * 1: security_golems. 2: security_golem_levels (paso 9.1, ver GolemLevelRepository).
     */
    public static final List<SqlAction> MIGRATIONS = List.of(
            MigrationRunner.sql(
                    "CREATE TABLE security_golems ("
                            + "city_id TEXT NOT NULL, "
                            + "slot INTEGER NOT NULL, "     // 0 = principal, 1.. = secundarios
                            + "entity_id TEXT, "            // NULL = muerto, pendiente de reaparecer
                            + "world TEXT NOT NULL, "
                            + "x REAL NOT NULL, "
                            + "y REAL NOT NULL, "
                            + "z REAL NOT NULL, "
                            + "PRIMARY KEY (city_id, slot))"),
            MigrationRunner.sql(
                    "CREATE TABLE security_golem_levels ("
                            + "city_id TEXT PRIMARY KEY, "
                            + "level INTEGER NOT NULL CHECK (level >= 1))"));

    @Override
    public List<Row> loadAll(Connection connection) throws SQLException {
        List<Row> rows = new ArrayList<>();
        try (PreparedStatement s = connection.prepareStatement(
                "SELECT city_id, slot, entity_id, world, x, y, z FROM security_golems");
             ResultSet r = s.executeQuery()) {
            while (r.next()) {
                String entity = r.getString(3);
                rows.add(new Row(UUID.fromString(r.getString(1)), r.getInt(2),
                        entity == null ? null : UUID.fromString(entity),
                        new CityLocation(r.getString(4), r.getDouble(5), r.getDouble(6), r.getDouble(7), 0, 0)));
            }
        }
        return rows;
    }

    /** Inserta o actualiza (ON CONFLICT DO UPDATE, como el resto de tablas). */
    @Override
    public void saveAll(Connection connection, Collection<Row> rows) throws SQLException {
        try (PreparedStatement s = connection.prepareStatement(
                "INSERT INTO security_golems (city_id, slot, entity_id, world, x, y, z) VALUES (?, ?, ?, ?, ?, ?, ?) "
                        + "ON CONFLICT(city_id, slot) DO UPDATE SET entity_id = excluded.entity_id, "
                        + "world = excluded.world, x = excluded.x, y = excluded.y, z = excluded.z")) {
            for (Row row : rows) {
                s.setString(1, row.cityId().toString());
                s.setInt(2, row.slot());
                if (row.entityId() == null) {
                    s.setNull(3, Types.VARCHAR);
                } else {
                    s.setString(3, row.entityId().toString());
                }
                s.setString(4, row.home().world());
                s.setDouble(5, row.home().x());
                s.setDouble(6, row.home().y());
                s.setDouble(7, row.home().z());
                s.addBatch();
            }
            s.executeBatch();
        }
    }

    /** Borra las filas de esos Gólems (al eliminar su ciudad). */
    public void deleteAll(Connection connection, Collection<Key> keys) throws SQLException {
        try (PreparedStatement s = connection.prepareStatement(
                "DELETE FROM security_golems WHERE city_id = ? AND slot = ?")) {
            for (Key key : keys) {
                s.setString(1, key.cityId().toString());
                s.setInt(2, key.slot());
                s.addBatch();
            }
            s.executeBatch();
        }
    }
}
