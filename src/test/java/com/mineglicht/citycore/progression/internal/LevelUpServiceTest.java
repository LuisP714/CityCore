package com.mineglicht.citycore.progression.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;

import org.bukkit.event.Event;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.mineglicht.citycore.cities.api.City;
import com.mineglicht.citycore.cities.api.CityLocation;
import com.mineglicht.citycore.cities.api.CityService;
import com.mineglicht.citycore.cities.api.CityState;
import com.mineglicht.citycore.cities.api.StateChange;
import com.mineglicht.citycore.citizenship.api.CitizenshipService;
import com.mineglicht.citycore.economy.api.ChargeResult;
import com.mineglicht.citycore.economy.api.EconomyCosts;
import com.mineglicht.citycore.economy.api.EconomyService;
import com.mineglicht.citycore.jp.api.JpService;
import com.mineglicht.citycore.jp.api.SpendResult;
import com.mineglicht.citycore.progression.api.events.CityLevelChanged;
import com.mineglicht.citycore.progression.internal.LevelUpService.Failure;
import com.mineglicht.citycore.progression.internal.LevelUpService.Result;

class LevelUpServiceTest {

    private static final long DAY = 86_400_000L;
    private static final long NOW = 1_000 * DAY;

    private final Cities cities = new Cities();
    private final Citizens citizens = new Citizens();
    private final Funds funds = new Funds();
    private final Totals jp = new Totals();
    private final Map<UUID, Long> lastSeen = new HashMap<>();
    private final Set<UUID> online = new HashSet<>();
    private final List<Event> events = new ArrayList<>();
    private CityLevelServiceImpl levels;
    private LevelUpService service;
    private UUID city;

    @BeforeEach
    void setUp() {
        levels = new CityLevelServiceImpl(new LevelRepository(), LevelRequirementsTest.requirements(LevelRequirementsTest.LEVELS, 14));
        // Nivel 2: 25 % con 500 JP; nivel 3: 30 % con 1500 JP. 14 días de inactividad.
        LevelRequirements requirements = LevelRequirementsTest.requirements(LevelRequirementsTest.LEVELS, 14);
        EconomyCosts costs = new EconomyCosts() {
            @Override
            public double expansionPricePerBlock(int cityLevel) {
                return 8;
            }

            @Override
            public OptionalLong cityLevelCost(int targetLevel) {
                return switch (targetLevel) {
                    case 2 -> OptionalLong.of(27000);
                    case 3 -> OptionalLong.of(80000);
                    default -> OptionalLong.empty();
                };
            }

            @Override
            public OptionalLong golemLevelCost(int targetLevel) {
                return OptionalLong.empty();
            }
        };
        service = new LevelUpService(levels, requirements, costs, funds, jp, () -> Optional.of(cities),
                () -> Optional.of(citizens), online::contains, id -> lastSeen.getOrDefault(id, 0L), () -> NOW,
                Runnable::run, events::add, Logger.getLogger("LevelUpServiceTest"));
        city = cities.add(CityState.ACTIVE);
    }

    /** Un ciudadano que se conectó hace "days" días, con "earned" JP ganados en total. */
    private UUID citizen(long days, long earned) {
        UUID id = UUID.randomUUID();
        citizens.add(city, id);
        lastSeen.put(id, NOW - days * DAY);
        jp.totals.put(id, earned);
        return id;
    }

    private Result levelUp() {
        return service.levelUp(city).join();
    }

    @Test
    void subeCobraYLanzaElEvento() {
        citizen(1, 600);
        citizen(1, 0);
        citizen(1, 0);
        citizen(1, 0); // 25 % de 4 = 1: basta con uno
        funds.fund = 30000;

        Result result = levelUp();

        assertTrue(result.success());
        assertEquals(2, levels.getLevel(city));
        assertEquals(3000, funds.fund);
        CityLevelChanged event = assertInstanceOf(CityLevelChanged.class, events.get(0));
        assertEquals(1, event.getOldLevel());
        assertEquals(2, event.getNewLevel());
    }

    @Test
    void losInactivosNoCuentan() {
        // 20 ciudadanos, 8 inactivos (30 días). Nivel 3: 30 % de los 12 activos = 3,6 → 4.
        levels.setLevel(city, 2);
        for (int i = 0; i < 8; i++) {
            citizen(30, 0);
        }
        for (int i = 0; i < 4; i++) {
            citizen(2, 2000);
        }
        for (int i = 0; i < 8; i++) {
            citizen(2, 0);
        }
        funds.fund = 100000;

        Result result = levelUp();

        assertTrue(result.success(), "Con todos contarían 6; con los activos bastan 4");
        assertEquals(12, result.progress().active());
        assertEquals(4, result.progress().required());
    }

    @Test
    void conectadoAhoraSiempreCuenta() {
        UUID id = citizen(100, 600);
        online.add(id);
        funds.fund = 30000;
        assertTrue(levelUp().success());
    }

    @Test
    void sinActivosHaceFaltaAlMenosUno() {
        citizen(30, 10000); // inactivo: no cuenta aunque tenga JP
        funds.fund = 30000;

        Result result = levelUp();

        assertEquals(Failure.JP_MISSING, result.failure());
        assertEquals(1, result.progress().required());
        assertEquals(1, levels.getLevel(city));
        assertEquals(30000, funds.fund, "No se cobra nada");
    }

    @Test
    void sinFondoNoSube() {
        citizen(1, 600);
        funds.fund = 100;

        assertEquals(Failure.INSUFFICIENT_FUNDS, levelUp().failure());
        assertEquals(1, levels.getLevel(city));
        assertTrue(events.isEmpty());
    }

    @Test
    void soloSiLaCiudadEstaActiva() {
        citizen(1, 600);
        funds.fund = 30000;
        for (CityState state : List.of(CityState.AT_WAR, CityState.RECOVERING, CityState.INACTIVE,
                CityState.BLOCKED)) {
            cities.setState(city, state, StateChange.Cause.ADMIN);
            assertEquals(Failure.NOT_ACTIVE, levelUp().failure(), state.name());
        }
        assertEquals(30000, funds.fund);
    }

    @Test
    void noPasaDelNivelMaximo() {
        levels.setLevel(city, 3);
        assertEquals(Failure.MAX_LEVEL, levelUp().failure());
    }

    @Test
    void unSegundoIntentoMientrasSubeSeRechaza() {
        citizen(1, 600);
        funds.fund = 100000;
        jp.pending = new CompletableFuture<>(); // la lectura de JP aún no ha terminado

        CompletableFuture<Result> first = service.levelUp(city);
        assertEquals(Failure.IN_PROGRESS, service.levelUp(city).join().failure());
        assertEquals(Failure.IN_PROGRESS, service.setLevel(city, 3).orElseThrow());

        jp.pending.complete(Map.copyOf(jp.totals));
        assertTrue(first.join().success());
        assertEquals(2, levels.getLevel(city), "Solo subió un nivel");
        assertEquals(100000 - 27000, funds.fund, "Solo se cobró una vez");
    }

    @Test
    void siCambiaElEstadoMientrasSeLeenLosJpNoSeCobra() {
        citizen(1, 600);
        funds.fund = 30000;
        jp.pending = new CompletableFuture<>();

        CompletableFuture<Result> attempt = service.levelUp(city);
        cities.setState(city, CityState.AT_WAR, StateChange.Cause.ADMIN);
        jp.pending.complete(Map.copyOf(jp.totals));

        assertEquals(Failure.NOT_ACTIVE, attempt.join().failure());
        assertEquals(30000, funds.fund);
    }

    @Test
    void siFallaLaLecturaDeJpEsUnErrorYSePuedeReintentar() {
        citizen(1, 600);
        funds.fund = 30000;
        jp.pending = CompletableFuture.failedFuture(new IllegalStateException("base de datos"));

        assertEquals(Failure.ERROR, levelUp().failure());
        jp.pending = null;
        assertTrue(levelUp().success(), "El intento fallido no deja la ciudad bloqueada");
    }

    @Test
    void elAdminFijaElNivelSinCobrar() {
        assertTrue(service.setLevel(city, 3).isEmpty());
        assertEquals(3, levels.getLevel(city));
        assertEquals(0, funds.fund);
        assertEquals(Failure.MAX_LEVEL, service.setLevel(city, 4).orElseThrow());
        assertEquals(Failure.MAX_LEVEL, service.setLevel(city, 0).orElseThrow());
    }

    @Test
    void ciudadEnEliminacion() {
        cities.markDeleting(city);
        assertEquals(Failure.BEING_DELETED, levelUp().failure());
        assertEquals(Failure.BEING_DELETED, service.setLevel(city, 2).orElseThrow());
        assertFalse(levels.has(city));
    }

    @Test
    void elNivelSinRequisitoNoLeeJp() {
        jp.pending = new CompletableFuture<>(); // si se leyera, no terminaría nunca
        LevelUpService.Progress progress = levelsWithoutJpRequirement();
        assertEquals(0, progress.required());
        assertTrue(progress.jpMet());
    }

    /** Un servicio cuyo nivel 2 no pide JP. */
    private LevelUpService.Progress levelsWithoutJpRequirement() {
        LevelRequirements free = LevelRequirementsTest.requirements("""
                levels:
                  1: { jp-requirement: { min-jp: 0, percent: 0 }, max-golem-level: 1 }
                  2: { jp-requirement: { min-jp: 0, percent: 0 }, max-golem-level: 1 }
                """, 14);
        EconomyCosts costs = new EconomyCosts() {
            @Override
            public double expansionPricePerBlock(int cityLevel) {
                return 8;
            }

            @Override
            public OptionalLong cityLevelCost(int targetLevel) {
                return OptionalLong.of(10);
            }

            @Override
            public OptionalLong golemLevelCost(int targetLevel) {
                return OptionalLong.empty();
            }
        };
        LevelUpService freeService = new LevelUpService(levels, free, costs, funds, jp, () -> Optional.of(cities),
                () -> Optional.of(citizens), online::contains, id -> 0L, () -> NOW, Runnable::run, events::add,
                Logger.getLogger("LevelUpServiceTest"));
        return freeService.progress(city).join();
    }

    // ---------- Falsos ----------

    private static final class Cities implements CityService {
        private final Map<UUID, City> cities = new HashMap<>();

        UUID add(CityState state) {
            UUID id = UUID.randomUUID();
            cities.put(id, new City(id, "Lugo", "lugo", Instant.EPOCH, state,
                    new CityLocation("world", 0, 64, 0, 0, 0), null, false));
            return id;
        }

        void markDeleting(UUID id) {
            City c = cities.get(id);
            cities.put(id, new City(c.id(), c.name(), c.key(), c.createdAt(), c.state(), c.spawn(),
                    c.specialization(), true));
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
            return Optional.empty();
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
            cities.put(cityId, cities.get(cityId).withState(state));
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
            return true;
        }
    }

    private static final class Citizens implements CitizenshipService {
        private final Map<UUID, Set<UUID>> byCity = new HashMap<>();

        void add(UUID cityId, UUID playerId) {
            byCity.computeIfAbsent(cityId, k -> new HashSet<>()).add(playerId);
        }

        @Override
        public Set<UUID> getCitizens(UUID cityId) {
            return Set.copyOf(byCity.getOrDefault(cityId, Set.of()));
        }

        @Override
        public boolean hasHadCity(UUID playerId) {
            return true;
        }

        @Override
        public Optional<UUID> getCityOf(UUID playerId) {
            return byCity.entrySet().stream().filter(e -> e.getValue().contains(playerId)).map(Map.Entry::getKey)
                    .findFirst();
        }

        @Override
        public int countCitizens(UUID cityId) {
            return getCitizens(cityId).size();
        }
    }

    private static final class Funds implements EconomyService {
        long fund;

        @Override
        public long getBalance(UUID cityId) {
            return fund;
        }

        @Override
        public ChargeResult charge(UUID cityId, long amount, String reason) {
            if (fund < amount) {
                return ChargeResult.INSUFFICIENT_FUNDS;
            }
            fund -= amount;
            return ChargeResult.OK;
        }

        @Override
        public void refund(UUID cityId, long amount) {
            fund += amount;
        }
    }

    /** JP ganados en total; con "pending" la lectura no termina hasta que la prueba quiera. */
    private static final class Totals implements JpService {
        final Map<UUID, Long> totals = new HashMap<>();
        CompletableFuture<Map<UUID, Long>> pending;

        @Override
        public CompletableFuture<Map<UUID, Long>> loadTotalsEarned(Collection<UUID> playerIds) {
            if (pending != null) {
                return pending;
            }
            Map<UUID, Long> result = new HashMap<>();
            for (UUID id : playerIds) {
                result.put(id, totals.getOrDefault(id, 0L));
            }
            return CompletableFuture.completedFuture(result);
        }

        @Override
        public boolean isLoaded(UUID playerId) {
            return true;
        }

        @Override
        public long getBalance(UUID playerId) {
            return 0;
        }

        @Override
        public boolean meets(UUID playerId, long requirement) {
            return false;
        }

        @Override
        public void add(UUID playerId, long amount, String reason) {
        }

        @Override
        public SpendResult spend(UUID playerId, long amount, String reason) {
            return SpendResult.INSUFFICIENT;
        }
    }
}
