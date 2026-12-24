package com.mineglicht.citycore.integration.residence;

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
 * Tabla residence_flag_backups. Solo se usa desde el hilo de la base de datos.
 *
 * Cuando el saqueo de un asedio abre las regiones de Residence de una ciudad, aquí se guarda
 * cómo estaba cada flag antes, para devolverlo después. Se guarda en la base de datos (no solo
 * en memoria) para que, si el servidor se apaga en pleno saqueo, al arrancar se puedan restaurar.
 * Al restaurar, las filas de esa ciudad se borran.
 */
public class ResidenceFlagBackup implements Repository<ResidenceFlagBackup.Row> {

    /**
     * Un flag de una región antes de abrirla.
     *
     * @param residence nombre completo de la región en Residence ("casa" o "casa.tienda" si es subzona)
     * @param state     TRUE o FALSE si estaba puesto; null si no lo estaba (heredaba el valor por defecto)
     */
    public record Row(UUID cityId, String residence, String flag, Boolean state) {
    }

    public static final String MODULE_ID = "residence";

    /** Nunca modificar una migración ya publicada. */
    public static final List<SqlAction> MIGRATIONS = List.of(
            MigrationRunner.sql(
                    "CREATE TABLE residence_flag_backups ("
                            + "city_id TEXT NOT NULL, "
                            + "residence TEXT NOT NULL, "
                            + "flag TEXT NOT NULL, "
                            + "state INTEGER, "                 // 1 = TRUE, 0 = FALSE, NULL = sin poner
                            + "PRIMARY KEY (city_id, residence, flag))"));

    @Override
    public List<Row> loadAll(Connection connection) throws SQLException {
        List<Row> rows = new ArrayList<>();
        try (PreparedStatement s = connection.prepareStatement(
                "SELECT city_id, residence, flag, state FROM residence_flag_backups");
             ResultSet r = s.executeQuery()) {
            while (r.next()) {
                int state = r.getInt(4);
                Boolean value = r.wasNull() ? null : state != 0;
                rows.add(new Row(UUID.fromString(r.getString(1)), r.getString(2), r.getString(3), value));
            }
        }
        return rows;
    }

    /** Inserta o actualiza las filas. */
    @Override
    public void saveAll(Connection connection, Collection<Row> rows) throws SQLException {
        try (PreparedStatement s = connection.prepareStatement(
                "INSERT INTO residence_flag_backups (city_id, residence, flag, state) VALUES (?, ?, ?, ?) "
                        + "ON CONFLICT(city_id, residence, flag) DO UPDATE SET state = excluded.state")) {
            for (Row row : rows) {
                s.setString(1, row.cityId().toString());
                s.setString(2, row.residence());
                s.setString(3, row.flag());
                if (row.state() == null) {
                    s.setNull(4, Types.INTEGER);
                } else {
                    s.setInt(4, row.state() ? 1 : 0);
                }
                s.addBatch();
            }
            s.executeBatch();
        }
    }

    /** Borra la copia de una ciudad (ya restaurada). */
    public void deleteCity(Connection connection, UUID cityId) throws SQLException {
        try (PreparedStatement s = connection.prepareStatement("DELETE FROM residence_flag_backups WHERE city_id = ?")) {
            s.setString(1, cityId.toString());
            s.executeUpdate();
        }
    }
}
