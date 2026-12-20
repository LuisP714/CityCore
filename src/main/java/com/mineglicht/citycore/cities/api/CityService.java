package com.mineglicht.citycore.cities.api;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

/**
 * API de SYS-01 para los demás módulos. Se obtiene del ServiceRegistry.
 * Todos los métodos se llaman en el hilo principal.
 *
 * El territorio está en TerritoryService; la expansión es interna del módulo (/cc expand).
 */
public interface CityService {

    Optional<City> getCity(UUID cityId);

    /** Busca por clave de comando ("la-rinconada"), sin distinguir mayúsculas. */
    Optional<City> getCityByKey(String key);

    /** Ciudad del jugador (consulta a SYS-02 por CitizenLookup). */
    Optional<City> getCityByPlayer(UUID playerId);

    /** Todas las ciudades, ordenadas por nombre. */
    Collection<City> getCities();

    Optional<CityState> getState(UUID cityId);

    /**
     * Cambia el estado de la ciudad si la transición está permitida para la causa
     * (ver "Reglas de los cambios de estado" en la especificación). Si cambia,
     * lanza el evento CityStateChanged.
     */
    StateChange.Result setState(UUID cityId, CityState state, StateChange.Cause cause);

    /** Capacidad de ciudadanos (la misma para todas: cities.capacity). */
    int getCapacity();

    /** Número de ciudadanos de la ciudad (consulta a SYS-02). */
    int countCitizens(UUID cityId);

    /**
     * true si la ciudad acepta ciudadanos nuevos: Activa o En recuperación,
     * sin eliminación en curso y con plaza libre.
     */
    boolean canAcceptCitizens(UUID cityId);
}
