package com.mineglicht.citycore.security.api;

import java.util.UUID;

/**
 * Nivel del Gólem de cada ciudad (SYS-04, paso 9.1). Es un dato propio de cada
 * ciudad, distinto del nivel de la ciudad, y nunca lo supera
 * (CityLevelService.getMaxGolemLevel). Se obtiene del ServiceRegistry y se usa
 * desde el hilo principal.
 */
public interface GolemLevelService {

    /** Nivel actual del Gólem de la ciudad (empieza en 1). */
    int getLevel(UUID cityId);

    /** Nivel actual, siguiente, coste y si se puede mejorar ahora (no cambia nada). */
    GolemUpgrade check(UUID cityId);

    /**
     * Mejora el Gólem un nivel: comprueba lo mismo que {@link #check}, cobra el
     * coste del fondo de la ciudad y aplica la vida y los secundarios nuevos.
     *
     * @return si se mejoró: blocker null, level el nivel nuevo, cost lo cobrado y nextLevel 0
     *         (para ver el siguiente, llamar otra vez a check); si no, el motivo
     */
    GolemUpgrade upgrade(UUID cityId);
}
