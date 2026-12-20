package com.mineglicht.citycore.integration.residence;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import com.mineglicht.citycore.core.deletion.CityDataParticipant;

/** Al eliminar una ciudad, borra su región de Residence (y sus protecciones). */
public class ResidenceDataParticipant implements CityDataParticipant {

    private final ResidenceAdapter residence;

    public ResidenceDataParticipant(ResidenceAdapter residence) {
        this.residence = residence;
    }

    @Override
    public String getName() {
        return ResidenceModule.ID;
    }

    @Override
    public CompletableFuture<Void> deleteCityData(UUID cityId) {
        if (!residence.deleteRegion(cityId)) {
            return CompletableFuture.failedFuture(new IllegalStateException("Residence no pudo borrar la región"));
        }
        return CompletableFuture.completedFuture(null);
    }

    @Override
    public CompletableFuture<Boolean> verify(UUID cityId) {
        return CompletableFuture.completedFuture(!residence.hasRegion(cityId));
    }
}
