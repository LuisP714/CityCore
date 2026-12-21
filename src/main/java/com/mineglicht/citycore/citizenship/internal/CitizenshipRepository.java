package com.mineglicht.citycore.citizenship.internal;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.mineglicht.citycore.core.storage.DatabaseProvider.SqlAction;
import com.mineglicht.citycore.core.storage.MigrationRunner;
import com.mineglicht.citycore.core.storage.Repository;

/**
 * Tabla citizenship_members. Solo se usa desde el hilo de la base de datos.
 *
 * Una fila por jugador que ha pertenecido alguna vez a una ciudad:
 * - city_id con valor: es ciudadano de esa ciudad.
 * - city_id NULL: tuvo ciudad y ya no tiene (no vuelve a la fase inicial).
 * - sin fila: nunca tuvo ciudad (fase inicial).
 * Por eso las filas nunca se borran: quitar la ciudad pone city_id a NULL.
 *
 * city_id no es una clave foránea a cities: esa tabla es de otro módulo, y al
 * eliminar una ciudad la ciudadanía se retira con su CityDataParticipant (paso 4.5).
 */
public class CitizenshipRepository implements Repository<CitizenshipRepository.Row> {

    /** Una fila: la ciudad actual del jugador, o null si ya no tiene. */
    public record Row(UUID playerId, UUID cityId) {
    }

    public static final String MODULE_ID = "citizenship";

    /** Nunca modificar una migración ya publicada. */
    public static final List<SqlAction> MIGRATIONS = List.of(
            MigrationRunner.sql(
                    "CREATE TABLE citizenship_members ("
                            + "player_id TEXT PRIMARY KEY, "
                            + "city_id TEXT)",                  // NULL = sin ciudad, pero ya tuvo una
                    // Para contar o listar los ciudadanos de una ciudad sin recorrer toda la tabla.
                    "CREATE INDEX citizenship_members_city ON citizenship_members (city_id)"),
            // Paso 4.3: jugadores que ya llegaron al requisito de JP para elegir ciudad.
            // Quedan desbloqueados aunque luego les baje el saldo ("no tendrá que volver a reunir los JP").
            MigrationRunner.sql("CREATE TABLE citizenship_unlocked (player_id TEXT PRIMARY KEY)"));

    @Override
    public List<Row> loadAll(Connection connection) throws SQLException {
        List<Row> rows = new ArrayList<>();
        try (PreparedStatement s = connection.prepareStatement(
                "SELECT player_id, city_id FROM citizenship_members");
             ResultSet r = s.executeQuery()) {
            while (r.next()) {
                String city = r.getString(2);
                rows.add(new Row(UUID.fromString(r.getString(1)), city == null ? null : UUID.fromString(city)));
            }
        }
        return rows;
    }

    /** Inserta o actualiza (ON CONFLICT DO UPDATE, como el resto de tablas). */
    @Override
    public void saveAll(Connection connection, Collection<Row> rows) throws SQLException {
        try (PreparedStatement s = connection.prepareStatement(
                "INSERT INTO citizenship_members (player_id, city_id) VALUES (?, ?) "
                        + "ON CONFLICT(player_id) DO UPDATE SET city_id = excluded.city_id")) {
            for (Row row : rows) {
                s.setString(1, row.playerId().toString());
                if (row.cityId() == null) {
                    s.setNull(2, Types.VARCHAR);
                } else {
                    s.setString(2, row.cityId().toString());
                }
                s.addBatch();
            }
            s.executeBatch();
        }
    }

    /** Jugadores con la selección de ciudad desbloqueada (tabla citizenship_unlocked). */
    public List<UUID> loadUnlocked(Connection connection) throws SQLException {
        List<UUID> players = new ArrayList<>();
        try (PreparedStatement s = connection.prepareStatement("SELECT player_id FROM citizenship_unlocked");
             ResultSet r = s.executeQuery()) {
            while (r.next()) {
                players.add(UUID.fromString(r.getString(1)));
            }
        }
        return players;
    }

    /** Añade jugadores desbloqueados (nunca se quitan; si ya estaban, no pasa nada). */
    public void saveUnlocked(Connection connection, Collection<UUID> players) throws SQLException {
        try (PreparedStatement s = connection.prepareStatement(
                "INSERT INTO citizenship_unlocked (player_id) VALUES (?) ON CONFLICT(player_id) DO NOTHING")) {
            for (UUID player : players) {
                s.setString(1, player.toString());
                s.addBatch();
            }
            s.executeBatch();
        }
    }
}
