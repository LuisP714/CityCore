package com.mineglicht.citycore.progression.internal;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import com.mineglicht.citycore.core.deletion.CityDataParticipant;

/** Al eliminar una ciudad, olvida su nivel (la fila la borra después el AsyncSaver). */
public class ProgressionDataParticipant implements CityDataParticipant {

    private final CityLevelServiceImpl levels;

    public ProgressionDataParticipant(CityLevelServiceImpl levels) {
        this.levels = levels;
    }

    @Override
    public String getName() {
        return "progression";
    }

    @Override
    public CompletableFuture<Void> deleteCityData(UUID cityId) {
        levels.remove(cityId);
        return CompletableFuture.completedFuture(null);
    }

    @Override
    public CompletableFuture<Boolean> verify(UUID cityId) {
        return CompletableFuture.completedFuture(!levels.has(cityId));
    }
}
