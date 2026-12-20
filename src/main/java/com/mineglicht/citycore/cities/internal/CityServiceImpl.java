package com.mineglicht.citycore.cities.internal;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

import org.bukkit.event.Event;

import com.mineglicht.citycore.cities.api.City;
import com.mineglicht.citycore.cities.api.CityLocation;
import com.mineglicht.citycore.cities.api.CityService;
import com.mineglicht.citycore.cities.api.CityState;
import com.mineglicht.citycore.cities.api.StateChange;
import com.mineglicht.citycore.cities.api.events.CityCreated;
import com.mineglicht.citycore.cities.api.events.CityDeleted;
import com.mineglicht.citycore.cities.api.events.CityStateChanged;
import com.mineglicht.citycore.cities.territory.api.Territory;
import com.mineglicht.citycore.cities.territory.internal.TerritoryRegions;
import com.mineglicht.citycore.cities.territory.internal.TerritoryServiceImpl;
import com.mineglicht.citycore.integration.residence.ResidenceAdapter;
import com.mineglicht.citycore.progression.api.CityLevelService;
import com.mineglicht.citycore.core.storage.AsyncSaver;
import com.mineglicht.citycore.core.storage.DatabaseProvider.SqlAction;

/**
 * Ciudades en memoria. Cada cambio marca la ciudad como pendiente de guardar
 * y el AsyncSaver escribe solo esas en su próximo ciclo.
 *
 * Todo se usa desde el hilo principal.
 */
public class CityServiceImpl implements CityService, AsyncSaver.SaveParticipant {

    private final CityRepository repository;
    private final CapacityManager capacity;
    private final IntSupplier maxCities;
    private final TerritoryServiceImpl territories;
    private final ResidenceAdapter residence;
    private final CityLevelService levels;
    private final Consumer<Event> events;
    private final Supplier<Instant> clock;

    private final Map<UUID, City> cities = new HashMap<>();
    /** Clave → id, para buscar por clave y comprobar que no se repite. */
    private final Map<String, UUID> byKey = new HashMap<>();

    private final Set<UUID> dirty = new LinkedHashSet<>();
    private List<UUID> lastSnapshot = List.of();

    /**
     * @param maxCities se lee en cada creación (cities.max-cities)
     * @param events    lanza un evento de Bukkit (en el plugin, PluginManager::callEvent)
     */
    public CityServiceImpl(CityRepository repository, CapacityManager capacity, IntSupplier maxCities,
                           TerritoryServiceImpl territories, ResidenceAdapter residence, CityLevelService levels,
                           Consumer<Event> events, Supplier<Instant> clock) {
        this.repository = repository;
        this.capacity = capacity;
        this.maxCities = maxCities;
        this.territories = territories;
        this.residence = residence;
        this.levels = levels;
        this.events = events;
        this.clock = clock;
    }

    /** Carga las ciudades leídas de la base de datos al arrancar. */
    public void load(Collection<City> loaded) {
        for (City city : loaded) {
            cities.put(city.id(), city);
            byKey.put(city.key(), city.id());
        }
    }

    // ---------- CityService (API) ----------

    @Override
    public Optional<City> getCity(UUID cityId) {
        return Optional.ofNullable(cities.get(cityId));
    }

    @Override
    public Optional<City> getCityByKey(String key) {
        UUID id = byKey.get(key.toLowerCase(Locale.ROOT));
        return id == null ? Optional.empty() : getCity(id);
    }

    @Override
    public Optional<City> getCityByPlayer(UUID playerId) {
        return capacity.getCityOf(playerId).flatMap(this::getCity);
    }

    @Override
    public Collection<City> getCities() {
        List<City> list = new ArrayList<>(cities.values());
        list.sort(Comparator.comparing(City::name, String.CASE_INSENSITIVE_ORDER));
        return list;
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
        if (city.pendingDeletion()) {
            return StateChange.Result.BEING_DELETED;
        }
        if (city.state() == state) {
            return StateChange.Result.NO_CHANGE;
        }
        if (!CityStateMachine.isAllowed(city.state(), state, cause)) {
            return StateChange.Result.INVALID_TRANSITION;
        }
        update(city.withState(state));
        events.accept(new CityStateChanged(cityId, city.state(), state, cause));
        return StateChange.Result.CHANGED;
    }

    @Override
    public int getCapacity() {
        return capacity.getCapacity();
    }

    @Override
    public int countCitizens(UUID cityId) {
        return capacity.countCitizens(cityId);
    }

    @Override
    public boolean canAcceptCitizens(UUID cityId) {
        City city = cities.get(cityId);
        return city != null
                && !city.pendingDeletion()
                && CityStateMachine.acceptsCitizens(city.state())
                && capacity.hasFreeSlot(cityId);
    }

    // ---------- Operaciones de administración (solo dentro del módulo) ----------

    /**
     * Crea una ciudad Activa con su territorio inicial centrado en center, que
     * también es su spawn. Orden: validar todo → crear la región de Residence →
     * guardar la ciudad. Si algo falla, no queda nada creado (lanza CityException).
     */
    public City createCity(String rawName, CityLocation center) {
        String name = CityNames.cleanName(rawName);
        String key = CityNames.toKey(name);
        if (byKey.containsKey(key)) {
            throw new CityException("city.duplicate", "key", key);
        }
        int limit = maxCities.getAsInt();
        if (cities.size() >= limit) {
            throw new CityException("city.limit", "limit", limit);
        }
        UUID id = UUID.randomUUID();
        Territory territory = territories.initialTerritory(center);
        territories.validate(null, territory, levels.getLevel(id), this::nameOf);
        createRegion(id, territory);

        City city = new City(id, name, key, clock.get(), CityState.ACTIVE, center, null, false);
        byKey.put(key, id);
        update(city);
        territories.put(id, territory);
        events.accept(new CityCreated(city));
        return city;
    }

    /** El spawn debe quedar dentro del territorio de la ciudad. */
    public City setSpawn(UUID cityId, CityLocation spawn) {
        City city = requireEditable(cityId);
        if (territories.getTerritory(cityId).isPresent() && !territories.contains(cityId, spawn)) {
            throw new CityException("spawn.outside-territory", "city", city.name());
        }
        return update(city.withSpawn(spawn));
    }

    /** null o vacío quita la especialización. */
    public City setSpecialization(UUID cityId, String rawLabel) {
        City city = requireEditable(cityId);
        String label = rawLabel == null || rawLabel.isBlank() ? null : CityNames.cleanLabel(rawLabel);
        return update(city.withSpecialization(label));
    }

    /** Marca o desmarca la eliminación en curso (lo usa CityDeletionCoordinator). */
    void setPendingDeletion(UUID cityId, boolean pending) {
        City city = cities.get(cityId);
        if (city != null && city.pendingDeletion() != pending) {
            update(city.withPendingDeletion(pending));
        }
    }

    /** Borra la ciudad de memoria (y de la base de datos en el próximo guardado). */
    void removeCity(UUID cityId) {
        City city = cities.remove(cityId);
        if (city == null) {
            return;
        }
        byKey.remove(city.key());
        dirty.add(cityId);
        territories.remove(cityId); // el territorio es parte de la ciudad (la región la borra Residence)
        events.accept(new CityDeleted(cityId, city.name()));
    }

    /** Nombre de una ciudad para los mensajes. */
    private String nameOf(UUID cityId) {
        City city = cities.get(cityId);
        return city == null ? cityId.toString() : city.name();
    }

    private void createRegion(UUID cityId, Territory territory) {
        boolean created;
        try {
            created = residence.createRegion(cityId, TerritoryRegions.toBounds(territory));
        } catch (RuntimeException e) {
            created = false;
        }
        if (!created) {
            throw new CityException("city.region-failed");
        }
    }

    // ---------- Guardado (AsyncSaver) ----------

    @Override
    public SqlAction snapshot() {
        if (dirty.isEmpty()) {
            return null;
        }
        List<City> upserts = new ArrayList<>();
        List<UUID> deletes = new ArrayList<>();
        for (UUID id : dirty) {
            City city = cities.get(id);
            if (city != null) {
                upserts.add(city);
            } else {
                deletes.add(id);
            }
        }
        lastSnapshot = new ArrayList<>(dirty);
        dirty.clear();
        return connection -> {
            // Primero los borrados: así una ciudad nueva puede reutilizar la clave de una borrada.
            if (!deletes.isEmpty()) {
                repository.deleteAll(connection, deletes);
            }
            if (!upserts.isEmpty()) {
                repository.saveAll(connection, upserts);
            }
        };
    }

    @Override
    public void onSaveFailed() {
        dirty.addAll(lastSnapshot);
    }

    // ---------- Interno ----------

    private City requireEditable(UUID cityId) {
        City city = cities.get(cityId);
        if (city == null) {
            throw new CityException("city.not-found");
        }
        if (city.pendingDeletion()) {
            throw new CityException("city.being-deleted", "city", city.name());
        }
        return city;
    }

    private City update(City city) {
        cities.put(city.id(), city);
        dirty.add(city.id());
        return city;
    }
}
