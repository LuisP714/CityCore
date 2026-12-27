package com.mineglicht.citycore.economy.internal;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.mineglicht.citycore.core.storage.DatabaseProvider.SqlAction;
import com.mineglicht.citycore.core.storage.MigrationRunner;

/**
 * Tablas economy_balances (saldo de GLICHTCOINS de cada jugador),
 * economy_city_funds (fondo colectivo de cada ciudad) y
 * economy_treasury (una sola fila: el tesoro del Estado) y economy_premium
 * (GLICHTMINES de cada jugador, que se guardan uno a uno al momento). Solo se usa desde
 * el hilo de la base de datos.
 *
 * No implementa Repository: son tablas que se guardan juntas (en la misma
 * transacción del AsyncSaver), para que el dinero nunca quede a medias en disco.
 */
public class CoinRepository {

    /** Saldo de un jugador o fondo de una ciudad: su id y la cantidad. */
    public record Balance(UUID id, long amount) {
    }

    /**
     * El tesoro.
     *
     * @param balance     lo que tiene ahora el Estado
     * @param totalIssued todo el dinero que existe en el juego (base + lo sumado por cada jugador nuevo)
     */
    public record Treasury(long balance, long totalIssued) {
    }

    public static final String MODULE_ID = "economy";

    /** Nunca modificar una migración ya publicada. */
    public static final List<SqlAction> MIGRATIONS = List.of(
            MigrationRunner.sql("CREATE TABLE economy_balances ("
                    + "player_id TEXT PRIMARY KEY, "
                    + "balance INTEGER NOT NULL CHECK (balance >= 0))"),
            MigrationRunner.sql("CREATE TABLE economy_treasury ("
                    + "id INTEGER PRIMARY KEY CHECK (id = 1), "
                    + "balance INTEGER NOT NULL CHECK (balance >= 0), "
                    + "total_issued INTEGER NOT NULL CHECK (total_issued >= 0))"),
            // 3 (paso 6.3): fondo colectivo de cada ciudad. Una ciudad sin fila tiene 0.
            MigrationRunner.sql("CREATE TABLE economy_city_funds ("
                    + "city_id TEXT PRIMARY KEY, "
                    + "balance INTEGER NOT NULL CHECK (balance >= 0))"),
            // 4 (paso 6.7): GLICHTMINES, la moneda que se compra en la tienda web. Fuera del tesoro.
            MigrationRunner.sql("CREATE TABLE economy_premium ("
                    + "player_id TEXT PRIMARY KEY, "
                    + "balance INTEGER NOT NULL CHECK (balance >= 0))"));

    /** Todos los saldos (se cargan al arrancar: Vault los consulta también de jugadores desconectados). */
    public Map<UUID, Long> loadBalances(Connection connection) throws SQLException {
        Map<UUID, Long> result = new HashMap<>();
        try (Statement s = connection.createStatement();
             ResultSet r = s.executeQuery("SELECT player_id, balance FROM economy_balances")) {
            while (r.next()) {
                result.put(UUID.fromString(r.getString(1)), r.getLong(2));
            }
        }
        return result;
    }

    /** El tesoro, o vacío si aún no existe (primer arranque). */
    public Optional<Treasury> loadTreasury(Connection connection) throws SQLException {
        try (Statement s = connection.createStatement();
             ResultSet r = s.executeQuery("SELECT balance, total_issued FROM economy_treasury WHERE id = 1")) {
            return r.next() ? Optional.of(new Treasury(r.getLong(1), r.getLong(2))) : Optional.empty();
        }
    }

    /** Inserta o actualiza saldos. */
    public void saveBalances(Connection connection, Collection<Balance> balances) throws SQLException {
        if (balances.isEmpty()) {
            return;
        }
        try (PreparedStatement s = connection.prepareStatement(
                "INSERT INTO economy_balances (player_id, balance) VALUES (?, ?) "
                        + "ON CONFLICT(player_id) DO UPDATE SET balance = excluded.balance")) {
            for (Balance balance : balances) {
                s.setString(1, balance.id().toString());
                s.setLong(2, balance.amount());
                s.addBatch();
            }
            s.executeBatch();
        }
    }

    /** Todos los fondos de las ciudades. */
    public Map<UUID, Long> loadFunds(Connection connection) throws SQLException {
        Map<UUID, Long> result = new HashMap<>();
        try (Statement s = connection.createStatement();
             ResultSet r = s.executeQuery("SELECT city_id, balance FROM economy_city_funds")) {
            while (r.next()) {
                result.put(UUID.fromString(r.getString(1)), r.getLong(2));
            }
        }
        return result;
    }

    /** Inserta o actualiza fondos. */
    public void saveFunds(Connection connection, Collection<Balance> funds) throws SQLException {
        if (funds.isEmpty()) {
            return;
        }
        try (PreparedStatement s = connection.prepareStatement(
                "INSERT INTO economy_city_funds (city_id, balance) VALUES (?, ?) "
                        + "ON CONFLICT(city_id) DO UPDATE SET balance = excluded.balance")) {
            for (Balance fund : funds) {
                s.setString(1, fund.id().toString());
                s.setLong(2, fund.amount());
                s.addBatch();
            }
            s.executeBatch();
        }
    }

    /** Borra los fondos de ciudades eliminadas. */
    public void deleteFunds(Connection connection, Collection<UUID> cityIds) throws SQLException {
        if (cityIds.isEmpty()) {
            return;
        }
        try (PreparedStatement s = connection.prepareStatement("DELETE FROM economy_city_funds WHERE city_id = ?")) {
            for (UUID id : cityIds) {
                s.setString(1, id.toString());
                s.addBatch();
            }
            s.executeBatch();
        }
    }

    /** Inserta o actualiza el tesoro. */
    public void saveTreasury(Connection connection, Treasury treasury) throws SQLException {
        try (PreparedStatement s = connection.prepareStatement(
                "INSERT INTO economy_treasury (id, balance, total_issued) VALUES (1, ?, ?) "
                        + "ON CONFLICT(id) DO UPDATE SET balance = excluded.balance, "
                        + "total_issued = excluded.total_issued")) {
            s.setLong(1, treasury.balance());
            s.setLong(2, treasury.totalIssued());
            s.executeUpdate();
        }
    }

    // ---------- GLICHTMINES ----------

    /** Todos los saldos de GLICHTMINES. */
    public Map<UUID, Long> loadPremium(Connection connection) throws SQLException {
        Map<UUID, Long> result = new HashMap<>();
        try (Statement s = connection.createStatement();
             ResultSet r = s.executeQuery("SELECT player_id, balance FROM economy_premium")) {
            while (r.next()) {
                result.put(UUID.fromString(r.getString(1)), r.getLong(2));
            }
        }
        return result;
    }

    /** Inserta o actualiza el saldo de GLICHTMINES de un jugador. */
    public void savePremium(Connection connection, UUID playerId, long balance) throws SQLException {
        try (PreparedStatement s = connection.prepareStatement(
                "INSERT INTO economy_premium (player_id, balance) VALUES (?, ?) "
                        + "ON CONFLICT(player_id) DO UPDATE SET balance = excluded.balance")) {
            s.setString(1, playerId.toString());
            s.setLong(2, balance);
            s.executeUpdate();
        }
    }
}
