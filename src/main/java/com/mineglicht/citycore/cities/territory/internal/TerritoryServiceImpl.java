package com.mineglicht.citycore.cities.territory.internal;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.IntSupplier;

import com.mineglicht.citycore.cities.api.CityLocation;
import com.mineglicht.citycore.cities.internal.CityException;
import com.mineglicht.citycore.cities.territory.api.Territory;
import com.mineglicht.citycore.cities.territory.api.TerritoryService;
import com.mineglicht.citycore.core.storage.AsyncSaver;
import com.mineglicht.citycore.core.storage.DatabaseProvider.SqlAction;
import com.mineglicht.citycore.integration.region.RegionBounds;

/**
 * Territorios en memoria; se guardan con el AsyncSaver (solo los que cambian).
 *
 * Importante: se registra en el AsyncSaver DESPUÉS que las ciudades, porque la
 * tabla territories apunta a cities: en cada guardado se escribe antes la ciudad.
 *
 * Se usa desde el hilo principal.
 */
public class TerritoryServiceImpl implements TerritoryService, AsyncSaver.SaveParticipant {

    private final TerritoryRepository repository;
    private final SizeLimits limits;
    private final IntSupplier minDistance;
    private final IntSupplier initialWidth;
    private final IntSupplier initialLength;
    private final Function<RegionBounds, Optional<String>> residenceCut;

    private final Map<UUID, Territory> territories = new HashMap<>();
    private final Set<UUID> dirty = new LinkedHashSet<>();
    private List<UUID> lastSnapshot = List.of();

    /** Sin comprobar regiones de Residence (para las pruebas). */
    public TerritoryServiceImpl(TerritoryRepository repository, SizeLimits limits, IntSupplier minDistance,
                                IntSupplier initialWidth, IntSupplier initialLength) {
        this(repository, limits, minDistance, initialWidth, initialLength, bounds -> Optional.empty());
    }

    /**
     * Los valores de config.yml se leen en cada uso (sirve /cc reload).
     *
     * @param residenceCut nombre de una región de Residence de jugador que un territorio dejaría
     *                     a medias (parte dentro, parte fuera), o vacío si no corta ninguna
     */
    public TerritoryServiceImpl(TerritoryRepository repository, SizeLimits limits, IntSupplier minDistance,
                                IntSupplier initialWidth, IntSupplier initialLength,
                                Function<RegionBounds, Optional<String>> residenceCut) {
        this.repository = repository;
        this.limits = limits;
        this.minDistance = minDistance;
        this.initialWidth = initialWidth;
        this.initialLength = initialLength;
        this.residenceCut = residenceCut;
    }

    public void load(Collection<TerritoryRepository.Row> rows) {
        rows.forEach(row -> territories.put(row.cityId(), row.territory()));
    }

    // ---------- TerritoryService (API) ----------

    @Override
    public Optional<Territory> getTerritory(UUID cityId) {
        return Optional.ofNullable(territories.get(cityId));
    }

    @Override
    public Optional<UUID> getCityAt(String world, int x, int z) {
        for (Map.Entry<UUID, Territory> entry : territories.entrySet()) {
            if (entry.getValue().contains(world, x, z)) {
                return Optional.of(entry.getKey());
            }
        }
        return Optional.empty();
    }

    @Override
    public OptionalDouble distanceToNearestCity(String world, double x, double z) {
        double best = Double.MAX_VALUE;
        for (Territory territory : territories.values()) {
            if (territory.world().equals(world)) {
                best = Math.min(best, territory.distanceTo(x, z));
            }
        }
        return best == Double.MAX_VALUE ? OptionalDouble.empty() : OptionalDouble.of(best);
    }

    // ---------- Dentro del módulo ----------

    /** Territorio inicial: territory.initial-width × initial-length centrado en el bloque del centro. */
    public Territory initialTerritory(CityLocation center) {
        return Territory.centered(center.world(), blockOf(center.x()), blockOf(center.z()),
                initialWidth.getAsInt(), initialLength.getAsInt());
    }

    /**
     * Comprueba que el territorio cabe en el máximo del nivel y no choca con el
     * de otra ciudad (ni queda a menos de territory.min-distance bloques libres).
     *
     * @param self   ciudad dueña (null si aún no existe)
     * @param nameOf nombre de una ciudad, para el mensaje de error
     */
    public void validate(UUID self, Territory candidate, int level, Function<UUID, String> nameOf) {
        SizeLimits.Size max = limits.maxFor(level);
        if (candidate.width() > max.width() || candidate.length() > max.length()) {
            throw new CityException("territory.too-big", "width", candidate.width(), "length", candidate.length(),
                    "level", level, "max-width", max.width(), "max-length", max.length());
        }
        int gap = minDistance.getAsInt();
        OverlapValidator.findConflict(candidate, self, territories, gap).ifPresent(other -> {
            throw gap > 0
                    ? new CityException("territory.conflict-gap", "city", nameOf.apply(other), "gap", gap)
                    : new CityException("territory.conflict", "city", nameOf.apply(other));
        });
        // Las regiones de Residence de los jugadores deben quedar enteras dentro de una ciudad:
        // un territorio que deje una a medias no se permite.
        residenceCut.apply(TerritoryRegions.toBounds(candidate)).ifPresent(residence -> {
            throw new CityException("territory.residence-cut", "residence", residence);
        });
    }

    /** true si el bloque está dentro del territorio de la ciudad. */
    public boolean contains(UUID cityId, CityLocation location) {
        Territory territory = territories.get(cityId);
        return territory != null && territory.contains(location.world(), blockOf(location.x()), blockOf(location.z()));
    }

    public void put(UUID cityId, Territory territory) {
        territories.put(cityId, territory);
        dirty.add(cityId);
    }

    public void remove(UUID cityId) {
        if (territories.remove(cityId) != null) {
            dirty.add(cityId);
        }
    }

    /** Coordenada de bloque: 10.7 → 10, -0.5 → -1 (por eso floor y no un simple (int)). */
    static int blockOf(double coordinate) {
        return (int) Math.floor(coordinate);
    }

    // ---------- Guardado (AsyncSaver) ----------

    @Override
    public SqlAction snapshot() {
        if (dirty.isEmpty()) {
            return null;
        }
        List<TerritoryRepository.Row> upserts = new ArrayList<>();
        List<UUID> deletes = new ArrayList<>();
        for (UUID id : dirty) {
            Territory territory = territories.get(id);
            if (territory != null) {
                upserts.add(new TerritoryRepository.Row(id, territory));
            } else {
                deletes.add(id);
            }
        }
        lastSnapshot = new ArrayList<>(dirty);
        dirty.clear();
        return connection -> {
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
}
