package com.mineglicht.citycore.security.internal.golem;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

import com.mineglicht.citycore.core.deletion.CityDataParticipant;

/**
 * Al eliminar una ciudad, la parte de SYS-04:
 * - cancela su asedio, vulnerabilidad o recuperación en curso (paso 5.6);
 * - borra sus Gólems: las entidades cargadas se quitan del mundo al momento y las
 *   filas las borra después el AsyncSaver. Un Gólem que estuviera en un chunk sin
 *   cargar se borra cuando ese chunk se cargue (ya no tiene fila);
 * - olvida el nivel de su Gólem (paso 9.1).
 * verify comprueba que la ciudad ya no tiene Gólems ni nivel guardado.
 */
public class GolemDataParticipant implements CityDataParticipant {

    private final GolemManager golems;
    private final GolemLevelManager levels;
    private final Consumer<UUID> removeEntity;
    private final Consumer<UUID> cancelSiege;

    /**
     * @param removeEntity quita del mundo la entidad con ese id, si está cargada
     * @param cancelSiege  cancela lo que tenga en curso la ciudad (asedio, vulnerabilidad, recuperación)
     */
    public GolemDataParticipant(GolemManager golems, GolemLevelManager levels, Consumer<UUID> removeEntity,
                                Consumer<UUID> cancelSiege) {
        this.golems = golems;
        this.levels = levels;
        this.removeEntity = removeEntity;
        this.cancelSiege = cancelSiege;
    }

    @Override
    public String getName() {
        return "security";
    }

    @Override
    public CompletableFuture<Void> deleteCityData(UUID cityId) {
        cancelSiege.accept(cityId);
        golems.forgetCity(cityId).forEach(removeEntity);
        levels.remove(cityId);
        return CompletableFuture.completedFuture(null);
    }

    @Override
    public CompletableFuture<Boolean> verify(UUID cityId) {
        return CompletableFuture.completedFuture(golems.count(cityId) == 0 && !levels.has(cityId));
    }
}
