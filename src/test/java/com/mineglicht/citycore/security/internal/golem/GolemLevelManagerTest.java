package com.mineglicht.citycore.security.internal.golem;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.logging.Logger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.mineglicht.citycore.cities.api.CityState;
import com.mineglicht.citycore.cities.api.StateChange;
import com.mineglicht.citycore.core.storage.AsyncSaver;
import com.mineglicht.citycore.core.storage.DatabaseProvider;
import com.mineglicht.citycore.core.storage.MigrationRunner;
import com.mineglicht.citycore.economy.api.ChargeResult;
import com.mineglicht.citycore.economy.api.EconomyService;
import com.mineglicht.citycore.security.api.GolemUpgrade;
import com.mineglicht.citycore.security.api.GolemUpgrade.Blocker;
import com.mineglicht.citycore.security.internal.FakeCities;

/** Reglas para mejorar el Gólem (paso 9.1), sin servidor. */
class GolemLevelManagerTest {

    private static final Logger LOGGER = Logger.getLogger("GolemLevelManagerTest");

    /** Fondo falso: cobra si alcanza. */
    private static final class FakeFunds implements EconomyService {
        final Map<UUID, Long> funds = new HashMap<>();
        boolean fail;

        @Override
        public long getBalance(UUID cityId) {
            return funds.getOrDefault(cityId, 0L);
        }

        @Override
        public ChargeResult charge(UUID cityId, long amount, String reason) {
            if (fail) {
                return ChargeResult.ERROR;
            }
            if (getBalance(cityId) < amount) {
                return ChargeResult.INSUFFICIENT_FUNDS;
            }
            funds.put(cityId, getBalance(cityId) - amount);
            return ChargeResult.OK;
        }

        @Override
        public void refund(UUID cityId, long amount) {
            funds.put(cityId, getBalance(cityId) + amount);
        }
    }

    @TempDir
    Path folder;

    private DatabaseProvider database;
    private AsyncSaver saver;
    private final FakeCities cities = new FakeCities();
    private final FakeFunds funds = new FakeFunds();
    /** Nivel máximo del Gólem que permite cada ciudad (CityLevelService). */
    private final Map<UUID, Integer> maxAllowed = new HashMap<>();
    /** Costes de economy.yml: nivel 2 y 3. */
    private final Map<Integer, Long> costs = new HashMap<>(Map.of(2, 13_500L, 3, 40_000L));
    /** Niveles aplicados a los Gólems (ciudad, nivel). */
    private final List<String> applied = new ArrayList<>();
    private GolemLevelManager levels;
    private UUID lugo;

    @BeforeEach
    void setUp() {
        database = new DatabaseProvider(folder.resolve("test.db"), LOGGER);
        database.open();
        new MigrationRunner(database).migrate(GolemRepository.MODULE_ID, GolemRepository.MIGRATIONS).join();
        levels = newManager();
        lugo = cities.add("Lugo", CityState.ACTIVE);
        maxAllowed.put(lugo, 3);
        funds.funds.put(lugo, 100_000L);
    }

    @AfterEach
    void tearDown() {
        database.close();
    }

    private GolemLevelManager newManager() {
        GolemLevelManager manager = new GolemLevelManager(new GolemLevelRepository(),
                GolemLevelsTest.levels(GolemLevelsTest.LEVELS), cities,
                cityId -> maxAllowed.getOrDefault(cityId, 1),
                level -> costs.containsKey(level) ? OptionalLong.of(costs.get(level)) : OptionalLong.empty(),
                funds, LOGGER);
        manager.setApplier((city, level) -> applied.add(city.name() + ":" + level));
        saver = new AsyncSaver(database, LOGGER, Runnable::run);
        saver.register("security-levels", manager);
        return manager;
    }

    @Test
    void empiezaEnElNivelUno() {
        assertEquals(1, levels.getLevel(lugo));
        assertEquals(new GolemLevels.Stats(200, 2, 80), levels.stats(lugo));
    }

    @Test
    void mejorarCobraDelFondoYAplicaElNivel() {
        GolemUpgrade check = levels.check(lugo);
        assertTrue(check.possible());
        assertEquals(2, check.nextLevel());
        assertEquals(13_500, check.cost());

        GolemUpgrade result = levels.upgrade(lugo);

        assertNull(result.blocker());
        assertEquals(2, result.level());
        assertEquals(2, levels.getLevel(lugo));
        assertEquals(100_000 - 13_500, funds.getBalance(lugo));
        assertEquals(List.of("Lugo:2"), applied);
    }

    @Test
    void nuncaSuperaLoQuePermiteLaCiudad() {
        maxAllowed.put(lugo, 1);
        assertEquals(Blocker.CITY_LEVEL_TOO_LOW, levels.upgrade(lugo).blocker());
        assertEquals(1, levels.getLevel(lugo));
        assertEquals(100_000, funds.getBalance(lugo), "No se cobra nada");
        assertTrue(applied.isEmpty());
    }

    @Test
    void enElNivelMaximoNoHaySiguiente() {
        levels.setLevel(lugo, 3);
        GolemUpgrade check = levels.check(lugo);
        assertEquals(Blocker.MAX_LEVEL, check.blocker());
        assertEquals(0, check.nextLevel());
    }

    @Test
    void unNivelSinCosteNoSePuedeAlcanzar() {
        costs.remove(2);
        assertEquals(Blocker.NO_COST, levels.upgrade(lugo).blocker());
        assertEquals(1, levels.getLevel(lugo));
    }

    @Test
    void soloConLaCiudadActiva() {
        // En guerra = asedio o vulnerabilidad; En recuperación; y los estados de administración.
        for (CityState state : List.of(CityState.AT_WAR, CityState.RECOVERING, CityState.INACTIVE,
                CityState.BLOCKED)) {
            cities.setState(lugo, state, StateChange.Cause.ADMIN);
            assertEquals(Blocker.NOT_ACTIVE, levels.upgrade(lugo).blocker(), state.name());
        }
        assertEquals(1, levels.getLevel(lugo));
        assertEquals(100_000, funds.getBalance(lugo));
    }

    @Test
    void sinFondoSuficienteNoSeMejora() {
        funds.funds.put(lugo, 13_499L);
        assertEquals(Blocker.INSUFFICIENT_FUNDS, levels.upgrade(lugo).blocker());
        assertEquals(1, levels.getLevel(lugo));
        assertEquals(13_499, funds.getBalance(lugo));
    }

    @Test
    void siElCobroFallaNoSeMejora() {
        funds.fail = true;
        assertEquals(Blocker.ERROR, levels.upgrade(lugo).blocker());
        assertEquals(1, levels.getLevel(lugo));
        assertTrue(applied.isEmpty());
    }

    @Test
    void unaCiudadEnEliminacionNoSeMejora() {
        cities.markPendingDeletion(lugo);
        assertEquals(Blocker.BEING_DELETED, levels.upgrade(lugo).blocker());
    }

    @Test
    void unaCiudadQueNoExisteNoSeMejora() {
        assertEquals(Blocker.CITY_NOT_FOUND, levels.check(UUID.randomUUID()).blocker());
    }

    @Test
    void elAdminFijaElNivelSinCosteYPuedeBajarlo() {
        assertEquals(Optional.empty(), levels.setLevel(lugo, 3));
        assertEquals(3, levels.getLevel(lugo));
        assertEquals(Optional.empty(), levels.setLevel(lugo, 1));
        assertEquals(1, levels.getLevel(lugo));
        assertEquals(100_000, funds.getBalance(lugo));
        assertEquals(List.of("Lugo:3", "Lugo:1"), applied);
    }

    @Test
    void elAdminTampocoSuperaLoQuePermiteLaCiudad() {
        maxAllowed.put(lugo, 2);
        assertEquals(Optional.of(GolemLevelManager.SetFailure.INVALID_LEVEL), levels.setLevel(lugo, 3));
        assertEquals(Optional.of(GolemLevelManager.SetFailure.INVALID_LEVEL), levels.setLevel(lugo, 0));
        assertEquals(2, levels.maxSettable(lugo));
    }

    @Test
    void elAdminNoCambiaElNivelDuranteUnAsedio() {
        cities.setState(lugo, CityState.AT_WAR, StateChange.Cause.SYSTEM);
        assertEquals(Optional.of(GolemLevelManager.SetFailure.BUSY), levels.setLevel(lugo, 2));
    }

    @Test
    void seGuardaYSeVuelveACargar() {
        levels.upgrade(lugo);
        saver.saveNow().join();

        GolemLevelManager reloaded = newManager();
        reloaded.load(database.submit(new GolemLevelRepository()::loadAll).join());

        assertEquals(2, reloaded.getLevel(lugo));
    }

    @Test
    void alEliminarLaCiudadSeBorraSuNivel() {
        levels.upgrade(lugo);
        saver.saveNow().join();
        assertTrue(levels.has(lugo));

        levels.remove(lugo);
        saver.saveNow().join();

        assertFalse(levels.has(lugo));
        assertTrue(database.submit(new GolemLevelRepository()::loadAll).join().isEmpty());
    }

    @Test
    void siFallaElGuardadoSeReintenta() {
        levels.upgrade(lugo);
        levels.snapshot(); // se "pierde": como si la escritura hubiera fallado
        levels.onSaveFailed();
        saver.saveNow().join();

        assertEquals(Map.of(lugo, 2), database.submit(new GolemLevelRepository()::loadAll).join());
    }
}
