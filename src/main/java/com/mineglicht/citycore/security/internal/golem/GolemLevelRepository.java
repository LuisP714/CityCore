package com.mineglicht.citycore.security.internal.golem;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Tabla security_golem_levels: el nivel del Gólem de cada ciudad (paso 9.1).
 * Una ciudad sin fila tiene el Gólem en el nivel 1. Solo se usa desde el hilo
 * de la base de datos.
 *
 * La tabla se crea en la migración 2 del módulo security (GolemRepository.MIGRATIONS:
 * cada módulo tiene una sola lista de migraciones).
 */
public class GolemLevelRepository {

    /** Todos los niveles (pocas ciudades: se cargan al arrancar). */
    public Map<UUID, Integer> loadAll(Connection connection) throws SQLException {
        Map<UUID, Integer> result = new HashMap<>();
        try (Statement s = connection.createStatement();
             ResultSet r = s.executeQuery("SELECT city_id, level FROM security_golem_levels")) {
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
                "INSERT INTO security_golem_levels (city_id, level) VALUES (?, ?) "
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
        try (PreparedStatement s = connection.prepareStatement(
                "DELETE FROM security_golem_levels WHERE city_id = ?")) {
            for (UUID id : cityIds) {
                s.setString(1, id.toString());
                s.addBatch();
            }
            s.executeBatch();
        }
    }
}
