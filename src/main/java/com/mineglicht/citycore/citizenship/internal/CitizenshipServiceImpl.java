package com.mineglicht.citycore.citizenship.internal;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import org.bukkit.event.Event;

import com.mineglicht.citycore.cities.api.CityService;
import com.mineglicht.citycore.citizenship.api.CitizenshipService;
import com.mineglicht.citycore.citizenship.api.events.CitizenJoined;
import com.mineglicht.citycore.citizenship.api.events.CitizenRemoved;
import com.mineglicht.citycore.core.storage.AsyncSaver;
import com.mineglicht.citycore.core.storage.DatabaseProvider.SqlAction;

/**
 * Ciudadanía en memoria; se guarda con el AsyncSaver (solo lo que cambia).
 *
 * Se carga entera al arrancar: solo hay filas de jugadores que han tenido ciudad
 * (como mucho, ciudades × capacidad más los que la perdieron), así que es poco.
 *
 * Hilos: todo (consultas y cambios) en el hilo principal, así que bastan mapas normales.
 */
public class CitizenshipServiceImpl implements CitizenshipService, AsyncSaver.SaveParticipant {

    private final CitizenshipRepository repository;
    private final CityService cities;
    private final Consumer<Event> events;

    /** Jugador → ciudad actual. Solo los que tienen ciudad ahora. */
    private final Map<UUID, UUID> cityOf = new HashMap<>();
    /** Ciudad → sus ciudadanos. Es el mismo dato que cityOf al revés, para contar sin recorrerlo todo. */
    private final Map<UUID, Set<UUID>> citizensOf = new HashMap<>();
    /** Jugadores que han tenido ciudad alguna vez (la tengan ahora o no). */
    private final Set<UUID> hadCity = new HashSet<>();
    /** Jugadores que ya llegaron al requisito de JP para elegir ciudad (paso 4.3). */
    private final Set<UUID> unlocked = new HashSet<>();

    private final Set<UUID> dirty = new LinkedHashSet<>();
    private final Set<UUID> dirtyUnlocked = new LinkedHashSet<>();
    private List<UUID> lastSnapshot = List.of();
    private List<UUID> lastUnlockedSnapshot = List.of();

    /** @param events lanza un evento de Bukkit (PluginManager::callEvent) */
    public CitizenshipServiceImpl(CitizenshipRepository repository, CityService cities, Consumer<Event> events) {
        this.repository = repository;
        this.cities = cities;
        this.events = events;
    }

    /** Carga los datos leídos al arrancar (no es un cambio: no se guarda ni lanza eventos). */
    public void load(Collection<CitizenshipRepository.Row> rows, Collection<UUID> unlockedPlayers) {
        for (CitizenshipRepository.Row row : rows) {
            hadCity.add(row.playerId());
            if (row.cityId() != null) {
                link(row.playerId(), row.cityId());
            }
        }
        unlocked.addAll(unlockedPlayers);
    }

    // ---------- CitizenshipService / CitizenLookup (API) ----------

    @Override
    public Optional<UUID> getCityOf(UUID playerId) {
        return Optional.ofNullable(cityOf.get(playerId));
    }

    @Override
    public int countCitizens(UUID cityId) {
        Set<UUID> citizens = citizensOf.get(cityId);
        return citizens == null ? 0 : citizens.size();
    }

    @Override
    public Set<UUID> getCitizens(UUID cityId) {
        Set<UUID> citizens = citizensOf.get(cityId);
        return citizens == null ? Set.of() : Set.copyOf(citizens);
    }

    @Override
    public boolean hasHadCity(UUID playerId) {
        return hadCity.contains(playerId);
    }

    /** Ciudades que tienen al menos un ciudadano (para comprobaciones al arrancar). */
    public Set<UUID> getCitiesWithCitizens() {
        return Set.copyOf(citizensOf.keySet());
    }

    // ---------- Cambios (solo dentro del módulo: GUI y comandos de administración) ----------

    /**
     * Mete al jugador en la ciudad si no tiene ciudad y la ciudad lo acepta
     * (CityService.canAcceptCitizens: estado, eliminación y plaza). Si entra,
     * lanza CitizenJoined. Si no, no cambia nada y dice por qué.
     */
    public JoinResult join(UUID playerId, UUID cityId, String reason) {
        if (cities.getCity(cityId).isEmpty()) {
            return JoinResult.CITY_NOT_FOUND;
        }
        if (cityOf.containsKey(playerId)) {
            return JoinResult.ALREADY_CITIZEN;
        }
        JoinResult refused = refusal(cityId);
        if (refused != null) {
            return refused;
        }
        link(playerId, cityId);
        hadCity.add(playerId);
        dirty.add(playerId);
        events.accept(new CitizenJoined(playerId, cityId, reason));
        return JoinResult.OK;
    }

    /**
     * Asigna la ciudad aunque el jugador ya tenga otra (comandos de administración, paso 4.4).
     * Primero se comprueba que la ciudad nueva lo acepta (capacidad, estado, eliminación) y
     * solo entonces se le quita la anterior: si la nueva lo rechaza, no cambia nada y el
     * jugador no se queda sin ciudad. Lanza CitizenRemoved (si tenía) y CitizenJoined.
     * Si ya es de esa ciudad devuelve ALREADY_CITIZEN.
     */
    public JoinResult reassign(UUID playerId, UUID cityId, String reason) {
        UUID current = cityOf.get(playerId);
        if (current == null) {
            return join(playerId, cityId, reason);
        }
        if (cities.getCity(cityId).isEmpty()) {
            return JoinResult.CITY_NOT_FOUND;
        }
        if (current.equals(cityId)) {
            return JoinResult.ALREADY_CITIZEN;
        }
        JoinResult refused = refusal(cityId);
        if (refused != null) {
            return refused;
        }
        remove(playerId, reason);
        return join(playerId, cityId, reason); // OK: la ciudad nueva no cambió al quitar la anterior
    }

    /** Por qué la ciudad no acepta ciudadanos ahora, o null si acepta. */
    private JoinResult refusal(UUID cityId) {
        if (cities.canAcceptCitizens(cityId)) {
            return null;
        }
        // canAcceptCitizens junta varias causas; se separa "llena" para poder dar un mensaje claro.
        return cities.countCitizens(cityId) >= cities.getCapacity()
                ? JoinResult.CITY_FULL
                : JoinResult.CITY_NOT_ACCEPTING;
    }

    /**
     * Quita al jugador de su ciudad: se queda sin ciudad y no vuelve a la fase inicial.
     * Lanza CitizenRemoved. Devuelve la ciudad que tenía, o vacío si no tenía ninguna.
     */
    public Optional<UUID> remove(UUID playerId, String reason) {
        UUID cityId = cityOf.remove(playerId);
        if (cityId == null) {
            return Optional.empty();
        }
        Set<UUID> citizens = citizensOf.get(cityId);
        citizens.remove(playerId);
        if (citizens.isEmpty()) {
            citizensOf.remove(cityId);
        }
        dirty.add(playerId);
        events.accept(new CitizenRemoved(playerId, cityId, reason));
        return Optional.of(cityId);
    }

    /** true si el jugador ya llegó alguna vez al requisito de JP para elegir ciudad. */
    public boolean isSelectionUnlocked(UUID playerId) {
        return unlocked.contains(playerId);
    }

    /** Desbloquea la selección de ciudad para siempre. Devuelve true si no lo estaba. */
    public boolean unlockSelection(UUID playerId) {
        if (!unlocked.add(playerId)) {
            return false;
        }
        dirtyUnlocked.add(playerId);
        return true;
    }

    private void link(UUID playerId, UUID cityId) {
        cityOf.put(playerId, cityId);
        citizensOf.computeIfAbsent(cityId, id -> new HashSet<>()).add(playerId);
    }

    // ---------- Guardado (AsyncSaver) ----------

    @Override
    public SqlAction snapshot() {
        if (dirty.isEmpty() && dirtyUnlocked.isEmpty()) {
            return null;
        }
        List<CitizenshipRepository.Row> rows = new ArrayList<>();
        for (UUID id : dirty) {
            rows.add(new CitizenshipRepository.Row(id, cityOf.get(id))); // null = sin ciudad
        }
        List<UUID> newlyUnlocked = new ArrayList<>(dirtyUnlocked);
        lastSnapshot = new ArrayList<>(dirty);
        lastUnlockedSnapshot = newlyUnlocked;
        dirty.clear();
        dirtyUnlocked.clear();
        return connection -> {
            repository.saveAll(connection, rows);
            repository.saveUnlocked(connection, newlyUnlocked);
        };
    }

    @Override
    public void onSaveFailed() {
        dirty.addAll(lastSnapshot);
        dirtyUnlocked.addAll(lastUnlockedSnapshot);
    }
}
