package com.mineglicht.citycore.security.internal.golem;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.IntFunction;
import java.util.function.ToIntFunction;
import java.util.logging.Level;
import java.util.logging.Logger;

import com.mineglicht.citycore.cities.api.City;
import com.mineglicht.citycore.cities.api.CityService;
import com.mineglicht.citycore.cities.api.CityState;
import com.mineglicht.citycore.core.storage.AsyncSaver;
import com.mineglicht.citycore.core.storage.DatabaseProvider.SqlAction;
import com.mineglicht.citycore.economy.api.ChargeResult;
import com.mineglicht.citycore.economy.api.EconomyService;
import com.mineglicht.citycore.security.api.GolemLevelService;
import com.mineglicht.citycore.security.api.GolemUpgrade;
import com.mineglicht.citycore.security.api.GolemUpgrade.Blocker;

/**
 * Nivel del Gólem de cada ciudad (paso 9.1), en memoria; los cambios se guardan
 * con el AsyncSaver. Solo hilo principal.
 *
 * Mejorar comprueba, en este orden: la ciudad existe y no se está eliminando →
 * hay un nivel siguiente en security.golems.levels → el nivel de la ciudad lo
 * permite → tiene coste en economy.yml → la ciudad está Activa (así no se mejora
 * en un asedio, la vulnerabilidad ni la recuperación) → el fondo alcanza.
 * Después cobra del fondo y aplica el nivel a los Gólems (vida en proporción y
 * secundarios nuevos). Todo ocurre en el hilo principal de una vez, así que no
 * hace falta impedir dos mejoras a la vez.
 *
 * Una ciudad sin dato tiene el Gólem en el nivel 1: no hace falta crear nada al
 * crear una ciudad.
 */
public class GolemLevelManager implements GolemLevelService, AsyncSaver.SaveParticipant {

    /** El Gólem empieza en el nivel 1 (propuesta Fase 2, §5). No es un valor de ajuste. */
    static final int INITIAL_LEVEL = 1;

    /** Por qué un admin no pudo fijar el nivel con /cc golem set. */
    public enum SetFailure {
        CITY_NOT_FOUND, BEING_DELETED,
        /** Asedio o vulnerabilidad en curso (ciudad En guerra): no debe cambiar el resultado. */
        BUSY,
        /** Fuera de 1..maxSettable. */
        INVALID_LEVEL
    }

    private final GolemLevelRepository repository;
    private final GolemLevels levels;
    private final CityService cities;
    private final ToIntFunction<UUID> maxGolemLevel;
    private final IntFunction<OptionalLong> cost;
    private final EconomyService economy;
    private final Logger logger;
    /** Aplica un nivel nuevo a los Gólems de la ciudad (GolemManager.applyLevel). */
    private BiConsumer<City, Integer> applier = (city, level) -> { };

    private final Map<UUID, Integer> golemLevels = new HashMap<>();
    private final Set<UUID> dirty = new LinkedHashSet<>();
    private final Set<UUID> deleted = new LinkedHashSet<>();
    private List<UUID> lastDirty = List.of();
    private List<UUID> lastDeleted = List.of();

    /**
     * @param maxGolemLevel hasta qué nivel permite el Gólem el nivel de la ciudad (CityLevelService)
     * @param cost          coste de mejorar a un nivel, o vacío si no tiene (EconomyCosts.golemLevelCost)
     */
    public GolemLevelManager(GolemLevelRepository repository, GolemLevels levels, CityService cities,
                             ToIntFunction<UUID> maxGolemLevel, IntFunction<OptionalLong> cost,
                             EconomyService economy, Logger logger) {
        this.repository = repository;
        this.levels = levels;
        this.cities = cities;
        this.maxGolemLevel = maxGolemLevel;
        this.cost = cost;
        this.economy = economy;
        this.logger = logger;
    }

    /** Quién aplica un nivel nuevo a los Gólems (se pone después: GolemManager necesita este servicio). */
    public void setApplier(BiConsumer<City, Integer> applier) {
        this.applier = applier;
    }

    /** Niveles leídos de la base de datos al arrancar. */
    public void load(Map<UUID, Integer> loaded) {
        golemLevels.clear();
        golemLevels.putAll(loaded);
    }

    @Override
    public int getLevel(UUID cityId) {
        return golemLevels.getOrDefault(cityId, INITIAL_LEVEL);
    }

    /** Valores (vida, secundarios) del nivel actual del Gólem de la ciudad. */
    public GolemLevels.Stats stats(UUID cityId) {
        return levels.stats(getLevel(cityId));
    }

    /** Nivel más alto de security.golems.levels. */
    public int maxLevel() {
        return levels.maxLevel();
    }

    /** Valores de un nivel (para mostrar lo que da el siguiente). */
    public GolemLevels.Stats statsOf(int level) {
        return levels.stats(level);
    }

    @Override
    public GolemUpgrade check(UUID cityId) {
        int level = getLevel(cityId);
        Optional<City> found = cities.getCity(cityId);
        if (found.isEmpty()) {
            return new GolemUpgrade(level, 0, 0, 0, Blocker.CITY_NOT_FOUND);
        }
        City city = found.get();
        int maxAllowed = maxGolemLevel.applyAsInt(cityId);
        if (city.pendingDeletion()) {
            return new GolemUpgrade(level, 0, 0, maxAllowed, Blocker.BEING_DELETED);
        }
        if (level >= levels.maxLevel()) {
            return new GolemUpgrade(level, 0, 0, maxAllowed, Blocker.MAX_LEVEL);
        }
        int next = level + 1;
        OptionalLong price = cost.apply(next);
        long amount = price.orElse(0);
        Blocker blocker = null;
        if (next > maxAllowed) {
            blocker = Blocker.CITY_LEVEL_TOO_LOW;
        } else if (price.isEmpty()) {
            blocker = Blocker.NO_COST;
        } else if (city.state() != CityState.ACTIVE) {
            blocker = Blocker.NOT_ACTIVE;
        } else if (economy.getBalance(cityId) < amount) {
            blocker = Blocker.INSUFFICIENT_FUNDS;
        }
        return new GolemUpgrade(level, next, amount, maxAllowed, blocker);
    }

    @Override
    public GolemUpgrade upgrade(UUID cityId) {
        GolemUpgrade check = check(cityId);
        if (!check.possible()) {
            return check;
        }
        City city = cities.getCity(cityId).orElseThrow(); // check() ya comprobó que existe
        int next = check.nextLevel();
        ChargeResult charged = economy.charge(cityId, check.cost(), "mejora del Gólem al nivel " + next);
        if (charged != ChargeResult.OK) {
            Blocker blocker = charged == ChargeResult.INSUFFICIENT_FUNDS ? Blocker.INSUFFICIENT_FUNDS : Blocker.ERROR;
            return new GolemUpgrade(check.level(), next, check.cost(), check.maxAllowed(), blocker);
        }
        setAndApply(city, next);
        logger.info("Gólem de " + city.name() + " mejorado al nivel " + next + " (" + check.cost()
                + " GLICHTCOINS del fondo).");
        return new GolemUpgrade(next, 0, check.cost(), check.maxAllowed(), null);
    }

    /** Nivel más alto que un admin puede fijar: el de la configuración, sin pasar del que permite la ciudad. */
    public int maxSettable(UUID cityId) {
        return Math.min(levels.maxLevel(), maxGolemLevel.applyAsInt(cityId));
    }

    /**
     * Un admin fija el nivel, sin coste (/cc golem set). Si baja, sobran secundarios
     * y se quitan (los aplica GolemManager.applyLevel).
     *
     * @return vacío si se cambió
     */
    public Optional<SetFailure> setLevel(UUID cityId, int level) {
        Optional<City> found = cities.getCity(cityId);
        if (found.isEmpty()) {
            return Optional.of(SetFailure.CITY_NOT_FOUND);
        }
        City city = found.get();
        if (city.pendingDeletion()) {
            return Optional.of(SetFailure.BEING_DELETED);
        }
        if (city.state() == CityState.AT_WAR) {
            return Optional.of(SetFailure.BUSY);
        }
        if (level < INITIAL_LEVEL || level > maxSettable(cityId)) {
            return Optional.of(SetFailure.INVALID_LEVEL);
        }
        setAndApply(city, level);
        return Optional.empty();
    }

    /** Guarda el nivel y lo aplica a los Gólems. Si aplicarlo falla, el nivel queda (se corrige al cargar el chunk). */
    private void setAndApply(City city, int level) {
        golemLevels.put(city.id(), level);
        dirty.add(city.id());
        deleted.remove(city.id());
        try {
            applier.accept(city, level);
        } catch (RuntimeException e) {
            logger.log(Level.SEVERE, "No se pudo aplicar el nivel " + level + " a los Gólems de " + city.name()
                    + "; se aplicará al cargar su chunk o al reiniciar.", e);
        }
    }

    /** Olvida el nivel de una ciudad eliminada. */
    public void remove(UUID cityId) {
        if (golemLevels.remove(cityId) != null) {
            dirty.remove(cityId);
            deleted.add(cityId);
        }
    }

    /** true si hay un nivel guardado de la ciudad (para verificar la eliminación). */
    public boolean has(UUID cityId) {
        return golemLevels.containsKey(cityId);
    }

    // ---------- AsyncSaver ----------

    @Override
    public SqlAction snapshot() {
        if (dirty.isEmpty() && deleted.isEmpty()) {
            return null;
        }
        Map<UUID, Integer> toSave = new HashMap<>();
        for (UUID id : dirty) {
            toSave.put(id, golemLevels.get(id));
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
            if (golemLevels.containsKey(id)) {
                dirty.add(id);
            }
        }
        for (UUID id : lastDeleted) {
            if (!golemLevels.containsKey(id)) {
                deleted.add(id);
            }
        }
    }
}
