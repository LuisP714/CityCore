package com.mineglicht.citycore.core.storage;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Collection;
import java.util.List;

/**
 * Interfaz base de los repositorios: la parte de cada módulo que sabe
 * convertir sus datos a filas de SQLite y al revés.
 *
 * Los métodos reciben la conexión porque SOLO se llaman desde el hilo de la
 * base de datos (dentro de DatabaseProvider.submit/execute o de un guardado
 * de AsyncSaver). Así varias escrituras pueden ir en la misma transacción.
 *
 * Cada módulo amplía esta interfaz con lo que necesite (por ejemplo, borrar
 * los datos de una ciudad).
 */
public interface Repository<T> {

    /** Lee todos los datos. Se usa al arrancar para cargarlos en memoria. */
    List<T> loadAll(Connection connection) throws SQLException;

    /** Inserta o actualiza los elementos indicados (solo los que cambiaron). */
    void saveAll(Connection connection, Collection<T> items) throws SQLException;
}
