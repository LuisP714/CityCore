package com.mineglicht.citycore.progression.internal;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.mineglicht.citycore.core.storage.AsyncSaver;
import com.mineglicht.citycore.core.storage.DatabaseProvider.SqlAction;
import com.mineglicht.citycore.progression.api.CityLevelService;

/**
 * Nivel de cada ciudad, en memoria (se cargan todos al arrancar: son pocas
 * ciudades). Los cambios se guardan con el AsyncSaver. Solo hilo principal.
 *
 * Una ciudad sin dato está en el nivel inicial (1); así no hace falta crear
 * nada al crear una ciudad.
 */
public class CityLevelServiceImpl implements CityLevelService, AsyncSaver.SaveParticipant {

    /** Las ciudades empiezan en el nivel 1 (especificación, SYS-01). No es un valor de ajuste. */
    static final int INITIAL_LEVEL = 1;

    private final LevelRepository repository;
    private final LevelRequirements requirements;
    private final Map<UUID, Integer> levels = new HashMap<>();
    private final Set<UUID> dirty = new LinkedHashSet<>();
    private final Set<UUID> deleted = new LinkedHashSet<>();
    private List<UUID> lastDirty = List.of();
    private List<UUID> lastDeleted = List.of();

    /** @param requirements cities.levels (para el nivel máximo del Gólem de cada nivel) */
    public CityLevelServiceImpl(LevelRepository repository, LevelRequirements requirements) {
        this.repository = repository;
        this.requirements = requirements;
    }

    /** Niveles leídos de la base de datos al arrancar. */
    public void load(Map<UUID, Integer> loaded) {
        levels.clear();
        levels.putAll(loaded);
    }

    @Override
    public int getLevel(UUID cityId) {
        return levels.getOrDefault(cityId, INITIAL_LEVEL);
    }

    @Override
    public int getMaxGolemLevel(UUID cityId) {
        return requirements.maxGolemLevel(getLevel(cityId));
    }

    /**
     * Cambia el nivel (la subida ya validada, o un admin). No lanza el evento:
     * lo lanza quien llama, cuando ya está todo hecho.
     *
     * @return el nivel anterior
     */
    public int setLevel(UUID cityId, int level) {
        if (level < INITIAL_LEVEL) {
            throw new IllegalArgumentException("Nivel no válido: " + level);
        }
        int old = getLevel(cityId);
        levels.put(cityId, level);
        dirty.add(cityId);
        deleted.remove(cityId);
        return old;
    }

    /** Olvida el nivel de una ciudad eliminada. */
    public void remove(UUID cityId) {
        if (levels.remove(cityId) != null) {
            dirty.remove(cityId);
            deleted.add(cityId);
        }
    }

    /** true si hay un nivel guardado de la ciudad (para verificar la eliminación). */
    public boolean has(UUID cityId) {
        return levels.containsKey(cityId);
    }

    // ---------- AsyncSaver ----------

    @Override
    public SqlAction snapshot() {
        if (dirty.isEmpty() && deleted.isEmpty()) {
            return null;
        }
        Map<UUID, Integer> toSave = new HashMap<>();
        for (UUID id : dirty) {
            toSave.put(id, levels.get(id));
        }
        List<UUID> toDelete = List.copyOf(deleted);
        lastDirty = List.copyOf(dirty);
        lastDeleted = toDelete;
        dirty.clear();
        deleted.clear();
        return connection -> {
            repository.saveAll(connection, toSave);
            repository.deleteAll(connection, toDelete);
        };
    }

    @Override
    public void onSaveFailed() {
        // Vuelven a quedar pendientes, salvo lo que cambió después (se guardará con su valor nuevo).
        for (UUID id : lastDirty) {
            if (levels.containsKey(id)) {
                dirty.add(id);
            }
        }
        for (UUID id : lastDeleted) {
            if (!levels.containsKey(id)) {
                deleted.add(id);
            }
        }
    }
}
