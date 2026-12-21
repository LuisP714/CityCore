package com.mineglicht.citycore.citizenship.internal;

import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.mineglicht.citycore.cities.api.City;
import com.mineglicht.citycore.cities.api.CityLocation;
import com.mineglicht.citycore.cities.api.CityService;
import com.mineglicht.citycore.cities.api.CityState;
import com.mineglicht.citycore.cities.api.StateChange;

/**
 * CityService de prueba: solo lo que usa la ciudadanía. canAcceptCitizens sigue
 * la regla de la especificación (Activa o En recuperación, sin eliminación, con plaza).
 */
final class FakeCities implements CityService {

    private final Map<UUID, City> cities = new HashMap<>();
    int capacity = 20;
    /** Quién cuenta los ciudadanos (el servicio que se prueba). */
    CitizenshipServiceImpl lookup;

    UUID add(String name, CityState state) {
        UUID id = UUID.randomUUID();
        cities.put(id, new City(id, name, name.toLowerCase(), Instant.EPOCH, state,
                new CityLocation("world", 0, 64, 0, 0, 0), null, false));
        return id;
    }

    void setState(UUID id, CityState state) {
        cities.put(id, cities.get(id).withState(state));
    }

    @Override
    public Optional<City> getCity(UUID cityId) {
        return Optional.ofNullable(cities.get(cityId));
    }

    @Override
    public Optional<City> getCityByKey(String key) {
        return cities.values().stream().filter(c -> c.key().equals(key)).findFirst();
    }

    @Override
    public Optional<City> getCityByPlayer(UUID playerId) {
        return lookup.getCityOf(playerId).flatMap(this::getCity);
    }

    @Override
    public Collection<City> getCities() {
        return cities.values();
    }

    @Override
    public Optional<CityState> getState(UUID cityId) {
        return getCity(cityId).map(City::state);
    }

    @Override
    public StateChange.Result setState(UUID cityId, CityState state, StateChange.Cause cause) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int getCapacity() {
        return capacity;
    }

    @Override
    public int countCitizens(UUID cityId) {
        return lookup.countCitizens(cityId);
    }

    @Override
    public boolean canAcceptCitizens(UUID cityId) {
        City city = cities.get(cityId);
        return city != null && !city.pendingDeletion()
                && (city.state() == CityState.ACTIVE || city.state() == CityState.RECOVERING)
                && countCitizens(cityId) < capacity;
    }
}
