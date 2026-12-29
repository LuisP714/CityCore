package com.mineglicht.citycore.security.internal;

import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.mineglicht.citycore.cities.api.City;
import com.mineglicht.citycore.cities.api.CityLocation;
import com.mineglicht.citycore.cities.api.CityService;
import com.mineglicht.citycore.cities.api.CityState;
import com.mineglicht.citycore.cities.api.StateChange;

/**
 * CityService falso para las pruebas de security, con las mismas reglas de estado que
 * SYS-01: SYSTEM solo Activa → En guerra → En recuperación → Activa (y En guerra → Activa
 * al cancelar); ADMIN cualquiera.
 */
public class FakeCities implements CityService {

    private final Map<UUID, City> cities = new LinkedHashMap<>();

    public UUID add(String name, CityState state) {
        UUID id = UUID.randomUUID();
        cities.put(id, new City(id, name, name.toLowerCase(), Instant.now(), state,
                new CityLocation("world", 0, 64, 0, 0, 0), null, false));
        return id;
    }

    /** Marca la ciudad como en eliminación (para las pruebas). */
    public void markPendingDeletion(UUID cityId) {
        cities.computeIfPresent(cityId, (id, city) -> city.withPendingDeletion(true));
    }

    @Override
    public Optional<City> getCity(UUID cityId) {
        return Optional.ofNullable(cities.get(cityId));
    }

    @Override
    public Optional<City> getCityByKey(String key) {
        return cities.values().stream().filter(city -> city.key().equals(key)).findFirst();
    }

    @Override
    public Optional<City> getCityByPlayer(UUID playerId) {
        return Optional.empty();
    }

    @Override
    public Collection<City> getCities() {
        return List.copyOf(cities.values());
    }

    @Override
    public Optional<CityState> getState(UUID cityId) {
        return getCity(cityId).map(City::state);
    }

    @Override
    public StateChange.Result setState(UUID cityId, CityState state, StateChange.Cause cause) {
        City city = cities.get(cityId);
        if (city == null) {
            return StateChange.Result.CITY_NOT_FOUND;
        }
        CityState from = city.state();
        if (from == state) {
            return StateChange.Result.NO_CHANGE;
        }
        boolean allowed = cause == StateChange.Cause.ADMIN
                || (from == CityState.ACTIVE && state == CityState.AT_WAR)
                || (from == CityState.AT_WAR && state == CityState.RECOVERING)
                || (from == CityState.AT_WAR && state == CityState.ACTIVE)
                || (from == CityState.RECOVERING && state == CityState.ACTIVE);
        if (!allowed) {
            return StateChange.Result.INVALID_TRANSITION;
        }
        cities.put(cityId, city.withState(state));
        return StateChange.Result.CHANGED;
    }

    @Override
    public int getCapacity() {
        return 20;
    }

    @Override
    public int countCitizens(UUID cityId) {
        return 0;
    }

    @Override
    public boolean canAcceptCitizens(UUID cityId) {
        return false;
    }
}
