package com.mineglicht.citycore.integration.region;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import com.mineglicht.citycore.core.deletion.CityDataParticipant;

/** Al eliminar una ciudad, borra su región (y sus protecciones). */
public class RegionDataParticipant implements CityDataParticipant {

    private final CityRegionAdapter regions;

    public RegionDataParticipant(CityRegionAdapter regions) {
        this.regions = regions;
    }

    @Override
    public String getName() {
        return RegionModule.ID;
    }

    @Override
    public CompletableFuture<Void> deleteCityData(UUID cityId) {
        if (!regions.deleteRegion(cityId)) {
            return CompletableFuture.failedFuture(new IllegalStateException("No se pudo borrar la región de la ciudad"));
        }
        return CompletableFuture.completedFuture(null);
    }

    @Override
    public CompletableFuture<Boolean> verify(UUID cityId) {
        return CompletableFuture.completedFuture(!regions.hasRegion(cityId));
    }
}
