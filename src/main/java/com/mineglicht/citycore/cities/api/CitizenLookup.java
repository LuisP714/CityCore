package com.mineglicht.citycore.cities.api;

import java.util.Optional;
import java.util.UUID;

/**
 * Consulta de ciudadanía que SYS-01 necesita, pero que pertenece a SYS-02.
 *
 * SYS-02 (citizenship) la implementa y la registra en el ServiceRegistry en el
 * paso 4. Así cities no depende de citizenship (es al revés). Mientras no esté
 * registrada, ninguna ciudad tiene ciudadanos.
 */
public interface CitizenLookup {

    /** Ciudad del jugador, o vacío si no tiene. */
    Optional<UUID> getCityOf(UUID playerId);

    /** Número de ciudadanos de la ciudad. */
    int countCitizens(UUID cityId);
}
