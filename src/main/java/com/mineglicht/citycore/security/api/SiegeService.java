package com.mineglicht.citycore.security.api;

import java.util.UUID;

/**
 * Asedios de ciudades (SYS-04). Lo registra el módulo security en el
 * ServiceRegistry; los demás módulos solo consultan.
 *
 * Se usa desde el hilo principal.
 */
public interface SiegeService {

    /** true si la ciudad tiene un asedio en curso (de su primer golpe hasta que se resuelve o se cancela). */
    boolean isUnderSiege(UUID cityId);
}
