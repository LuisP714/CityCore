package com.mineglicht.citycore.infection.api;

import org.bukkit.entity.Entity;

/**
 * Infección del mundo (paso 11). Se obtiene del ServiceRegistry. Hilo principal.
 */
public interface InfectionService {

    /** Tier de infección del mob: 0 si es normal, 1 a 3 si está infectado (guardado en su PDC). */
    int tierOf(Entity entity);

    /**
     * true si el mob es un refuerzo que llamó un infectado (11.2). Las recompensas por
     * matarlo las decide SYS-07 (rewards.yml).
     */
    boolean isReinforcement(Entity entity);
}
