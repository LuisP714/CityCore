package com.mineglicht.citycore.citizenship.internal;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;

import com.mineglicht.citycore.cities.api.City;
import com.mineglicht.citycore.cities.api.CityService;
import com.mineglicht.citycore.core.deletion.CityDataParticipant;

/**
 * Al eliminar una ciudad (paso 4.5), retira la ciudadanía a todos sus ciudadanos:
 * quedan sin ciudad, donde estén, sin volver a la fase inicial, y conservan sus
 * datos personales (especificación, "Eliminación"). Cada uno lanza CitizenRemoved,
 * así CitizenRegionSync les quita también los permisos en la región.
 *
 * Los datos están en memoria: se borran al momento y el AsyncSaver guarda las filas
 * después. verify comprueba que la ciudad ya no tiene ciudadanos.
 */
public class CitizenshipDataParticipant implements CityDataParticipant {

    static final String REASON = "ciudad eliminada";

    private final CitizenshipServiceImpl citizenship;
    private final CityService cities;
    private final BiConsumer<UUID, String> notifyPlayer;

    /** @param notifyPlayer avisa al jugador (si está conectado) de que su ciudad se eliminó: (jugador, nombre) */
    public CitizenshipDataParticipant(CitizenshipServiceImpl citizenship, CityService cities,
                                      BiConsumer<UUID, String> notifyPlayer) {
        this.citizenship = citizenship;
        this.cities = cities;
        this.notifyPlayer = notifyPlayer;
    }

    @Override
    public String getName() {
        return CitizenshipModule.ID;
    }

    @Override
    public CompletableFuture<Void> deleteCityData(UUID cityId) {
        // Durante la eliminación la ciudad aún existe (marcada "en eliminación"): se puede leer su nombre.
        String name = cities.getCity(cityId).map(City::name).orElse(cityId.toString());
        for (UUID playerId : citizenship.getCitizens(cityId)) { // getCitizens devuelve una copia
            citizenship.remove(playerId, REASON);
            notifyPlayer.accept(playerId, name);
        }
        return CompletableFuture.completedFuture(null);
    }

    @Override
    public CompletableFuture<Boolean> verify(UUID cityId) {
        return CompletableFuture.completedFuture(citizenship.countCitizens(cityId) == 0);
    }
}
