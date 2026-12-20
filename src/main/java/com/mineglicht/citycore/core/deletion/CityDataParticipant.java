package com.mineglicht.citycore.core.deletion;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Un módulo que guarda datos de ciudades y debe borrarlos cuando se elimina una.
 *
 * Cada módulo borra SOLO sus propios datos (ciudadanía, JP colectivos, defensas,
 * regiones de Residence...). El coordinador de SYS-01 llama a todos los
 * participantes y solo da la eliminación por completada si todos verifican.
 *
 * Los dos métodos se llaman en el hilo principal y devuelven un CompletableFuture:
 * - Si los datos están en memoria, se borran al momento y se devuelve un resultado
 *   ya terminado (CompletableFuture.completedFuture(...)); las filas de la base de
 *   datos las borra después el AsyncSaver.
 * - Si hace falta consultar la base de datos, se hace en el hilo de
 *   DatabaseProvider, sin congelar el servidor.
 */
public interface CityDataParticipant {

    /** Nombre para los mensajes y la consola, por ejemplo "citizenship". Único. */
    String getName();

    /** Borra todos los datos de este módulo asociados a la ciudad. */
    CompletableFuture<Void> deleteCityData(UUID cityId);

    /** true si ya no queda ningún dato de este módulo asociado a la ciudad. */
    CompletableFuture<Boolean> verify(UUID cityId);
}
