package com.mineglicht.citycore.security.api;

/**
 * Cómo está la mejora del Gólem de una ciudad (paso 9.1): lo que necesita el menú
 * de ciudad (paso 10.3) para mostrar el botón de mejorar.
 *
 * @param level      nivel actual del Gólem (después de mejorar, si {@code upgrade} tuvo éxito)
 * @param nextLevel  nivel siguiente, o 0 si ya está en el máximo de la configuración (o si upgrade tuvo éxito)
 * @param cost       coste en GLICHTCOINS del nivel siguiente (0 si no hay siguiente o no tiene coste);
 *                   después de un upgrade con éxito, lo que se cobró
 * @param maxAllowed hasta qué nivel deja mejorarlo el nivel de la ciudad
 * @param blocker    por qué no se puede mejorar ahora, o null si se puede (o si ya se mejoró)
 */
public record GolemUpgrade(int level, int nextLevel, long cost, int maxAllowed, Blocker blocker) {

    /** Por qué no se puede mejorar el Gólem. */
    public enum Blocker {
        /** La ciudad no existe. */
        CITY_NOT_FOUND,
        /** La ciudad se está eliminando. */
        BEING_DELETED,
        /** Ya está en el nivel más alto de security.golems.levels. */
        MAX_LEVEL,
        /** El nivel de la ciudad no deja subir más el Gólem (CityLevelService.getMaxGolemLevel). */
        CITY_LEVEL_TOO_LOW,
        /** El nivel siguiente no tiene coste en economy.yml (costs.golem-level): no se puede alcanzar. */
        NO_COST,
        /** La ciudad no está Activa: asedio, vulnerabilidad, recuperación, Inactiva o Bloqueada. */
        NOT_ACTIVE,
        /** El fondo de la ciudad no alcanza. */
        INSUFFICIENT_FUNDS,
        /** Fallo interno al cobrar; no se cobró nada. */
        ERROR
    }

    /** true si no hay nada que lo impida. */
    public boolean possible() {
        return blocker == null;
    }
}
