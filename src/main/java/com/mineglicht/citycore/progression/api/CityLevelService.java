package com.mineglicht.citycore.progression.api;

import java.util.UUID;

/**
 * Nivel de las ciudades (SYS-06). SYS-01 lo consulta para el tamaño máximo del
 * territorio y el precio por bloque; SYS-04, para el nivel máximo del Gólem.
 * Cuando cambia, se lanza {@link com.mineglicht.citycore.progression.api.events.CityLevelChanged}.
 * Se usa desde el hilo principal.
 */
public interface CityLevelService {

    /** Nivel actual de la ciudad (empieza en 1). */
    int getLevel(UUID cityId);

    /**
     * Hasta qué nivel se puede mejorar el Gólem de la ciudad según su nivel actual
     * (cities.levels.&lt;nivel&gt;.max-golem-level; nunca supera el nivel de la ciudad).
     * Desde el paso 7.2; es default solo para no romper otras implementaciones.
     */
    default int getMaxGolemLevel(UUID cityId) {
        throw new UnsupportedOperationException("getMaxGolemLevel no está implementado.");
    }
}
