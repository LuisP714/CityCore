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
 * Un jugador sin fila tiene 0 JP y 0 ganados (no se escribe nada hasta que cambia).
 */
public class JpRepository {

    /**
     * Una fila: los JP de un jugador.
     *
     * @param balance     saldo actual (baja al gastar)
     * @param totalEarned JP ganados en total (historial: nunca baja)
     */
    public record Row(UUID playerId, long balance, long totalEarned) {

        /** Un jugador que aún no tiene fila. */
        public static Row empty(UUID playerId) {
            return new Row(playerId, 0, 0);
        }
    }

    public static final String MODULE_ID = "jp";

    /** Nunca modificar una migración ya publicada. */
    public static final List<SqlAction> MIGRATIONS = List.of(
            MigrationRunner.sql("CREATE TABLE jp_balances ("
                    + "player_id TEXT PRIMARY KEY, "
                    + "balance INTEGER NOT NULL CHECK (balance >= 0))"),
            // 2 (paso 6.0): JP ganados en total, para el requisito de nivel de la ciudad.
            MigrationRunner.sql("ALTER TABLE jp_balances ADD COLUMN "
                    + "total_earned INTEGER NOT NULL DEFAULT 0 CHECK (total_earned >= 0)"));

    /** JP guardados del jugador, o una fila vacía (0 y 0) si no tiene. */
    public Row load(Connection connection, UUID playerId) throws SQLException {
        try (PreparedStatement s = connection.prepareStatement(
                "SELECT balance, total_earned FROM jp_balances WHERE player_id = ?")) {
            s.setString(1, playerId.toString());
            try (ResultSet r = s.executeQuery()) {
                return r.next() ? new Row(playerId, r.getLong(1), r.getLong(2)) : Row.empty(playerId);
            }
        }
    }

    /** Varios a la vez (al arrancar, para los jugadores ya conectados). Los que no tienen fila, vacía. */
    public Map<UUID, Row> loadMany(Connection connection, Collection<UUID> playerIds) throws SQLException {
        Map<UUID, Row> result = new HashMap<>();
        for (UUID id : playerIds) {
            result.put(id, load(connection, id));
        }
        return result;
    }

    /** Inserta o actualiza (ON CONFLICT DO UPDATE, como el resto de tablas). */
    public void saveAll(Connection connection, Collection<Row> rows) throws SQLException {
        try (PreparedStatement s = connection.prepareStatement(
                "INSERT INTO jp_balances (player_id, balance, total_earned) VALUES (?, ?, ?) "
                        + "ON CONFLICT(player_id) DO UPDATE SET balance = excluded.balance, "
                        + "total_earned = excluded.total_earned")) {
            for (Row row : rows) {
                s.setString(1, row.playerId().toString());
                s.setLong(2, row.balance());
                s.setLong(3, row.totalEarned());
                s.addBatch();
            }
            s.executeBatch();
        }
    }
}
