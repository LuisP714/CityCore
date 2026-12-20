package com.mineglicht.citycore.cities.internal;

import java.util.Optional;
import java.util.UUID;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

import com.mineglicht.citycore.cities.api.CitizenLookup;

/**
 * Capacidad de ciudadanos. SYS-01 fija la capacidad (cities.capacity, la misma
 * para todas) y SYS-02 sabe cuántos ciudadanos hay, a través de CitizenLookup.
 */
public class CapacityManager {

    private final IntSupplier capacity;
    private final Supplier<Optional<CitizenLookup>> lookup;

    /**
     * @param capacity se lee en cada uso, así /cc reload cambia el valor al momento
     * @param lookup   la consulta de SYS-02, si ya está registrada
     */
    public CapacityManager(IntSupplier capacity, Supplier<Optional<CitizenLookup>> lookup) {
        this.capacity = capacity;
        this.lookup = lookup;
    }

    public int getCapacity() {
        return capacity.getAsInt();
    }

    public int countCitizens(UUID cityId) {
        return lookup.get().map(l -> l.countCitizens(cityId)).orElse(0);
    }

    public Optional<UUID> getCityOf(UUID playerId) {
        return lookup.get().flatMap(l -> l.getCityOf(playerId));
    }

    /** true si hay plaza. Si se bajó la capacidad, nadie es expulsado: solo no entra nadie más. */
    public boolean hasFreeSlot(UUID cityId) {
        return countCitizens(cityId) < getCapacity();
    }
}
