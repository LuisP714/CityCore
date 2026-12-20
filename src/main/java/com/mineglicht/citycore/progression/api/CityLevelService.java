package com.mineglicht.citycore.progression.api;

import java.util.UUID;

/**
 * Nivel de las ciudades (SYS-06). SYS-01 lo consulta para el tamaño máximo del
 * territorio. Cuando cambia, se lanza {@link com.mineglicht.citycore.progression.api.events.CityLevelChanged}.
 *
 * En Alpha es un stub (StubCityLevelService).
 */
public interface CityLevelService {

    /** Nivel actual de la ciudad (empieza en 1). */
    int getLevel(UUID cityId);
}
