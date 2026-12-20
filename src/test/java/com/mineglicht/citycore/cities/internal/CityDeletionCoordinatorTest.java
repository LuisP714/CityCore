package com.mineglicht.citycore.cities.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.Event;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.mineglicht.citycore.cities.api.City;
import com.mineglicht.citycore.cities.api.CityLocation;
import com.mineglicht.citycore.cities.api.events.CityDeleted;
import com.mineglicht.citycore.cities.territory.internal.SizeLimits;
import com.mineglicht.citycore.cities.territory.internal.TerritoryRepository;
import com.mineglicht.citycore.cities.territory.internal.TerritoryServiceImpl;
import com.mineglicht.citycore.core.deletion.CityDataParticipant;
import com.mineglicht.citycore.core.deletion.CityDataRegistry;
import com.mineglicht.citycore.integration.residence.PendingResidenceAdapter;

class CityDeletionCoordinatorTest {

    private static final Logger LOGGER = Logger.getLogger("CityDeletionCoordinatorTest");
    private static final CityLocation SPAWN = new CityLocation("world", 0, 64, 0, 0, 0);

    private final List<Event> events = new ArrayList<>();
    private final CityDataRegistry registry = new CityDataRegistry();
    private CityServiceImpl cities;
    private TerritoryServiceImpl territories;
    private CityDeletionCoordinator coordinator;
    private City lugo;

    @BeforeEach
    void setUp() {
        CapacityManager capacity = new CapacityManager(() -> 20, Optional::empty);
        YamlConfiguration sizes = new YamlConfiguration();
        sizes.set("1.width", 100);
        sizes.set("1.length", 100);
        territories = new TerritoryServiceImpl(new TerritoryRepository(), new SizeLimits(() -> sizes),
                () -> 0, () -> 50, () -> 50);
        cities = new CityServiceImpl(new CityRepository(), capacity, () -> 4, territories,
                new PendingResidenceAdapter(LOGGER), cityId -> 1, events::add, Instant::now);
        // En las pruebas el "hilo principal" ejecuta al momento; tiempo límite corto.
        coordinator = new CityDeletionCoordinator(cities, registry, Runnable::run,
                () -> Duration.ofMillis(200), LOGGER);
        lugo = cities.createCity("Lugo", SPAWN);
    }

    /** Módulo de ejemplo con datos de ciudad en memoria. */
    static class FakeModule implements CityDataParticipant {
        final String name;
        final Set<UUID> data = new HashSet<>();
        boolean failDelete;
        boolean forgetToDelete; // borra "mal": verify devolverá false
        boolean neverAnswers;
        int deleteCalls;

        FakeModule(String name, UUID city) {
            this.name = name;
            data.add(city);
        }

        @Override
        public String getName() {
            return name;
        }

        @Override
        public CompletableFuture<Void> deleteCityData(UUID cityId) {
            deleteCalls++;
            if (neverAnswers) {
                return new CompletableFuture<>(); // nunca termina
            }
            if (failDelete) {
                throw new IllegalStateException("disco lleno");
            }
            if (!forgetToDelete) {
                data.remove(cityId);
            }
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public CompletableFuture<Boolean> verify(UUID cityId) {
            return CompletableFuture.completedFuture(!data.contains(cityId));
        }
    }

    @Test
    void siTodosVerificanSeBorraLaCiudad() {
        FakeModule citizenship = new FakeModule("citizenship", lugo.id());
        FakeModule residence = new FakeModule("residence", lugo.id());
        registry.register(citizenship);
        registry.register(residence);

        CityDeletionCoordinator.Report report = coordinator.delete(lugo.id()).join();

        assertTrue(report.completed());
        assertTrue(cities.getCity(lugo.id()).isEmpty());
        assertTrue(cities.getCityByKey("lugo").isEmpty(), "La clave queda libre");
        assertTrue(territories.getTerritory(lugo.id()).isEmpty(), "Su territorio también");
        assertTrue(events.get(events.size() - 1) instanceof CityDeleted);
        assertFalse(coordinator.isRunning(lugo.id()));
    }

    @Test
    void sinParticipantesTambienSeBorra() {
        assertTrue(coordinator.delete(lugo.id()).join().completed());
    }

    @Test
    void siUnoNoVerificaQuedaIncompletaYSePuedeReintentar() {
        FakeModule ok = new FakeModule("citizenship", lugo.id());
        FakeModule bad = new FakeModule("jp", lugo.id());
        bad.forgetToDelete = true;
        registry.register(ok);
        registry.register(bad);

        CityDeletionCoordinator.Report report = coordinator.delete(lugo.id()).join();

        assertFalse(report.completed());
        assertEquals(1, report.failures().size());
        assertEquals(new CityDeletionCoordinator.Failure("jp", CityDeletionCoordinator.Reason.NOT_VERIFIED, ""),
                report.failures().get(0));
        City city = cities.getCity(lugo.id()).orElseThrow();
        assertTrue(city.pendingDeletion(), "Queda como eliminación incompleta");

        bad.forgetToDelete = false;
        assertTrue(coordinator.delete(lugo.id()).join().completed(), "El reintento termina el trabajo");
        assertEquals(2, ok.deleteCalls, "Reintentar vuelve a llamar a todos: cada uno borra lo que le queda");
    }

    @Test
    void unErrorDeUnModuloNoRompeALosDemas() {
        FakeModule broken = new FakeModule("security", lugo.id());
        broken.failDelete = true;
        FakeModule ok = new FakeModule("residence", lugo.id());
        registry.register(broken);
        registry.register(ok);

        CityDeletionCoordinator.Report report = coordinator.delete(lugo.id()).join();

        assertFalse(report.completed());
        assertEquals(List.of(new CityDeletionCoordinator.Failure("security", CityDeletionCoordinator.Reason.FAILED,
                "disco lleno")), report.failures());
        assertEquals("security: falló (disco lleno)", report.failures().get(0).describe());
        assertTrue(ok.data.isEmpty(), "Los demás borran igualmente");
    }

    @Test
    void unModuloQueNoRespondeAgotaElTiempo() {
        FakeModule slow = new FakeModule("lento", lugo.id());
        slow.neverAnswers = true;
        registry.register(slow);

        CityDeletionCoordinator.Report report = coordinator.delete(lugo.id()).join();

        assertEquals(List.of(new CityDeletionCoordinator.Failure("lento", CityDeletionCoordinator.Reason.TIMEOUT, "")),
                report.failures());
        assertTrue(cities.getCity(lugo.id()).orElseThrow().pendingDeletion());
    }

    @Test
    void noSeLanzanDosEliminacionesALaVez() {
        FakeModule slow = new FakeModule("lento", lugo.id());
        slow.neverAnswers = true;
        registry.register(slow);

        CompletableFuture<CityDeletionCoordinator.Report> first = coordinator.delete(lugo.id());

        assertTrue(coordinator.isRunning(lugo.id()));
        assertThrows(CityException.class, () -> coordinator.delete(lugo.id()));
        first.join();
    }

    @Test
    void ciudadInexistente() {
        assertThrows(CityException.class, () -> coordinator.delete(UUID.randomUUID()));
    }
}
