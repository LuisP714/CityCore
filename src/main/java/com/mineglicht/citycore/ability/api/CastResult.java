package com.mineglicht.citycore.ability.api;

/** Resultado de pedir que se lance una habilidad. */
public enum CastResult {
    /** Lanzada: su efecto ocurre ya o tras el aviso previo. Empieza su enfriamiento. */
    CAST,
    /** Aún en enfriamiento para quien la lanza. */
    ON_COOLDOWN,
    /** No existe o no está configurada en abilities.yml. */
    UNKNOWN,
    /** Quien la lanza no está vivo o no es válido. */
    INVALID_CASTER
}
