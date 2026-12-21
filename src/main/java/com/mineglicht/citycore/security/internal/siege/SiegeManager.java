package com.mineglicht.citycore.security.internal.siege;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import com.mineglicht.citycore.security.api.SiegeService;

/**
 * Asedios en curso. Solo viven en memoria: la especificación cancela los asedios
 * si el servidor se reinicia, así que no hace falta guardarlos.
 *
 * Paso 5.1: solo el registro de qué ciudades están en asedio (ninguna todavía).
 * Empezar, resolver y cancelar asedios llega en los pasos 5.4 a 5.6.
 */
public class SiegeManager implements SiegeService {

    private final Set<UUID> underSiege = new HashSet<>();

    @Override
    public boolean isUnderSiege(UUID cityId) {
        return underSiege.contains(cityId);
    }
}
