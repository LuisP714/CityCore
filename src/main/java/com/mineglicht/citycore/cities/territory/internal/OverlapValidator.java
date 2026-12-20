package com.mineglicht.citycore.cities.territory.internal;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.mineglicht.citycore.cities.territory.api.Territory;

/**
 * Comprueba que un territorio no se solape con el de otra ciudad ni quede a
 * menos de territory.min-distance bloques libres de él.
 */
public final class OverlapValidator {

    private OverlapValidator() {
    }

    /**
     * Primera ciudad con la que choca el candidato, o vacío si no choca con ninguna.
     *
     * @param self la ciudad dueña del candidato (se ignora su propio territorio), o null si es nueva
     */
    public static Optional<UUID> findConflict(Territory candidate, UUID self, Map<UUID, Territory> all, int gap) {
        for (Map.Entry<UUID, Territory> entry : all.entrySet()) {
            if (!entry.getKey().equals(self) && candidate.conflictsWith(entry.getValue(), gap)) {
                return Optional.of(entry.getKey());
            }
        }
        return Optional.empty();
    }
}
