package com.mineglicht.citycore.jp.internal;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.mineglicht.citycore.core.storage.DatabaseProvider.SqlAction;
import com.mineglicht.citycore.core.storage.MigrationRunner;

/**
 * Tabla jp_balances. Solo se usa desde el hilo de la base de datos.
 *
 * No implementa Repository a propósito: Repository obliga a cargar todo al
 * arrancar, y los saldos se cargan jugador a jugador al entrar al servidor.
 * Un jugador sin fila tiene 0 JP (no se escribe nada hasta que cambia).
 */
public class JpRepository {

    /** Una fila: el saldo de un jugador. */
    public record Row(UUID playerId, long balance) {
    }

    public static final String MODULE_ID = "jp";

    /** Nunca modificar una migración ya publicada. */
    public static final List<SqlAction> MIGRATIONS = List.of(
            MigrationRunner.sql("CREATE TABLE jp_balances ("
                    + "player_id TEXT PRIMARY KEY, "
                    + "balance INTEGER NOT NULL CHECK (balance >= 0))"));

    /** Saldo guardado del jugador, o 0 si no tiene fila. */
    public long load(Connection connection, UUID playerId) throws SQLException {
        try (PreparedStatement s = connection.prepareStatement(
                "SELECT balance FROM jp_balances WHERE player_id = ?")) {
            s.setString(1, playerId.toString());
            try (ResultSet r = s.executeQuery()) {
                return r.next() ? r.getLong(1) : 0;
            }
        }
    }

    /** Varios a la vez (al arrancar, para los jugadores ya conectados). Los que no tienen fila, 0. */
    public Map<UUID, Long> loadMany(Connection connection, Collection<UUID> playerIds) throws SQLException {
        Map<UUID, Long> result = new HashMap<>();
        for (UUID id : playerIds) {
            result.put(id, load(connection, id));
        }
        return result;
    }

    /** Inserta o actualiza (ON CONFLICT DO UPDATE, como el resto de tablas). */
    public void saveAll(Connection connection, Collection<Row> rows) throws SQLException {
        try (PreparedStatement s = connection.prepareStatement(
                "INSERT INTO jp_balances (player_id, balance) VALUES (?, ?) "
                        + "ON CONFLICT(player_id) DO UPDATE SET balance = excluded.balance")) {
            for (Row row : rows) {
                s.setString(1, row.playerId().toString());
                s.setLong(2, row.balance());
                s.addBatch();
            }
            s.executeBatch();
        }
    }
}
