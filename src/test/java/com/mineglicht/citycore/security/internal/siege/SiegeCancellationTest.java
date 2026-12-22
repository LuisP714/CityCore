package com.mineglicht.citycore.security.internal.siege;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

import org.bukkit.event.Event;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.mineglicht.citycore.cities.api.CityState;
import com.mineglicht.citycore.cities.api.StateChange;
import com.mineglicht.citycore.cities.api.events.CityStateChanged;
import com.mineglicht.citycore.core.storage.DatabaseProvider;
import com.mineglicht.citycore.core.storage.MigrationRunner;
import com.mineglicht.citycore.core.timer.PersistentTimerService;
import com.mineglicht.citycore.security.api.events.SiegeCancelled;
import com.mineglicht.citycore.security.api.events.SiegeEnded;
import com.mineglicht.citycore.security.internal.FakeCities;
import com.mineglicht.citycore.security.internal.FakeResidence;
import com.mineglicht.citycore.security.internal.RecoveryService;
import com.mineglicht.citycore.security.internal.VulnerabilityService;
import com.mineglicht.citycore.security.internal.golem.GolemFactory;

/** Cancelaciones (paso 5.6): administrador, eliminación y reinicio, con temporizadores reales y reloj falso. */
class SiegeCancellationTest {

    private static final Logger LOGGER = Logger.getLogger("SiegeCancellationTest");
    private static final int ATTACK = 600;
    private static final int VULNERABILITY = 300;
    private static final int COOLDOWN = 3600;
    private static final UUID ANA = UUID.randomUUID();

    @TempDir
    Path folder;

    private long fakeNanos;
    private DatabaseProvider database;
    private PersistentTimerService timers;
    private final FakeCities cities = new FakeCities();
    private final FakeResidence residence = new FakeResidence();
    private final List<String> broadcasts = new ArrayList<>();
    private final List<Event> events = new ArrayList<>();
    private final List<UUID> healed = new ArrayList<>();
    private RecoveryService recovery;
    private VulnerabilityService vulnerability;
    private SiegeManager sieges;
    private UUID lugo;

    @BeforeEach
    void setUp() {
        database = new DatabaseProvider(folder.resolve("test.db"), LOGGER);
        database.open();
        lugo = cities.add("Lugo", CityState.ACTIVE);
        startServices();
    }

    /** Crea los servicios (como al arrancar el plugin) sobre la misma base de datos y reloj. */
    private void startServices() {
        timers = new PersistentTimerService(database, new MigrationRunner(database), LOGGER, () -> fakeNanos);
        timers.load();
        SiegeManager.Broadcast broadcast = (key, values) -> broadcasts.add(key);
        recovery = new RecoveryService(cities, timers, broadcast, LOGGER, result -> COOLDOWN);
        vulnerability = new VulnerabilityService(cities, residence, timers, recovery, broadcast, LOGGER,
                () -> VULNERABILITY);
        sieges = new SiegeManager(cities, timers, vulnerability, recovery, broadcast, events::add, LOGGER,
                () -> ATTACK, healed::add);
    }

    @AfterEach
    void tearDown() {
        database.close();
    }

    private void advance(int seconds) {
        fakeNanos += TimeUnit.SECONDS.toNanos(seconds);
        timers.tick();
    }

    private CityState state() {
        return cities.getState(lugo).orElseThrow();
    }

    /** Lo que hace SYS-01 cuando un administrador cambia el estado: cambiarlo y lanzar el evento. */
    private void adminSets(CityState newState) {
        CityState old = state();
        assertEquals(StateChange.Result.CHANGED, cities.setState(lugo, newState, StateChange.Cause.ADMIN));
        sieges.onStateChanged(new CityStateChanged(lugo, old, newState, StateChange.Cause.ADMIN));
    }

    private long count(Class<? extends Event> type) {
        return events.stream().filter(type::isInstance).count();
    }

    @Test
    void unAdminCancelaElAsedioSinVencedor() {
        sieges.start(lugo, "Lugo", ANA, "Ana");
        assertEquals(CityState.AT_WAR, state());

        adminSets(CityState.INACTIVE);

        assertFalse(sieges.isUnderSiege(lugo));
        SiegeCancelled cancelled = (SiegeCancelled) events.get(events.size() - 1);
        assertEquals(SiegeManager.REASON_ADMIN, cancelled.getReason());
        assertTrue(broadcasts.contains("siege.cancelled"));
        assertEquals(List.of(lugo), healed); // defensas restauradas
        advance(ATTACK);                     // el temporizador de ataque ya no hace nada
        assertEquals(0, count(SiegeEnded.class));
        assertEquals(CityState.INACTIVE, state());
    }

    @Test
    void unAdminCancelaLaVulnerabilidadYSeRestauraLaProteccion() {
        sieges.start(lugo, "Lugo", ANA, "Ana");
        sieges.onGolemDeath(lugo, GolemFactory.MAIN_SLOT); // ganan los atacantes
        assertTrue(vulnerability.isVulnerable(lugo));
        assertFalse(residence.protection.get(lugo));

        adminSets(CityState.BLOCKED);

        assertFalse(vulnerability.isVulnerable(lugo));
        assertTrue(residence.protection.get(lugo));
        assertEquals(0, count(SiegeCancelled.class)); // ya hubo vencedor
        assertTrue(broadcasts.contains("siege.cancelled"));
        assertFalse(sieges.holdsRespawn(lugo, GolemFactory.MAIN_SLOT)); // el principal ya puede reaparecer
        advance(VULNERABILITY);
        assertEquals(CityState.BLOCKED, state());     // no pasa a la recuperación
        assertFalse(recovery.isRecovering(lugo));
    }

    @Test
    void unAdminCancelaLaRecuperacion() {
        sieges.start(lugo, "Lugo", ANA, "Ana");
        advance(ATTACK); // ganan los defensores
        assertTrue(recovery.isRecovering(lugo));

        adminSets(CityState.INACTIVE);

        assertFalse(recovery.isRecovering(lugo));
        assertFalse(broadcasts.contains("siege.cancelled")); // no había asedio ni vulnerabilidad
    }

    @Test
    void cancelarSinNadaEnCursoNoHaceNada() {
        assertFalse(sieges.cancel(lugo, SiegeManager.REASON_ADMIN, true, true));

        assertTrue(events.isEmpty());
        assertTrue(broadcasts.isEmpty());
        assertTrue(healed.isEmpty());
    }

    @Test
    void alEliminarLaCiudadNoSeTocaLaProteccion() {
        sieges.start(lugo, "Lugo", ANA, "Ana");
        sieges.onGolemDeath(lugo, GolemFactory.MAIN_SLOT);

        assertTrue(sieges.cancel(lugo, SiegeManager.REASON_DELETED, false, false));

        assertFalse(residence.protection.get(lugo)); // la región ya la borró Residence
        assertFalse(broadcasts.contains("siege.cancelled"));
    }

    @Test
    void alReiniciarUnaCiudadEnGuerraVuelveAActiva() {
        sieges.start(lugo, "Lugo", ANA, "Ana");
        sieges.onGolemDeath(lugo, GolemFactory.MAIN_SLOT); // vulnerable: protección apagada
        events.clear();

        startServices(); // "reinicio": lo que estaba en memoria se pierde
        sieges.recoverAfterRestart();

        assertEquals(CityState.ACTIVE, state());
        assertTrue(residence.protection.get(lugo));
        SiegeCancelled cancelled = (SiegeCancelled) events.get(0);
        assertEquals(SiegeManager.REASON_RESTART, cancelled.getReason());
        assertTrue(healed.contains(lugo));
    }

    @Test
    void alReiniciarTodasLasCiudadesRecuperanLaProteccion() {
        UUID fresno = cities.add("Fresno", CityState.INACTIVE);

        sieges.recoverAfterRestart();

        assertTrue(residence.protection.get(lugo));
        assertTrue(residence.protection.get(fresno));
        assertTrue(events.isEmpty()); // ninguna estaba En guerra
    }

    @Test
    void enRecuperacionSinTemporizadorVuelveAActiva() {
        cities.setState(lugo, CityState.AT_WAR, StateChange.Cause.SYSTEM);
        cities.setState(lugo, CityState.RECOVERING, StateChange.Cause.SYSTEM); // como las del paso 5.4

        sieges.recoverAfterRestart();

        assertEquals(CityState.ACTIVE, state());
    }

    // ---------- status (paso 5.7, /cc siege) ----------

    @Test
    void estadoEnCadaFaseConSuTiempo() {
        assertEquals(SiegeManager.Phase.NONE, sieges.status(lugo).phase());
        assertTrue(sieges.status(lugo).remaining().isEmpty());

        sieges.start(lugo, "Lugo", ANA, "Ana");
        advance(100);
        assertEquals(new SiegeManager.Status(SiegeManager.Phase.SIEGE, java.util.Optional.of(Duration.ofSeconds(ATTACK - 100))),
                sieges.status(lugo));

        sieges.onGolemDeath(lugo, GolemFactory.MAIN_SLOT);
        assertEquals(SiegeManager.Phase.VULNERABLE, sieges.status(lugo).phase());
        assertEquals(Duration.ofSeconds(VULNERABILITY), sieges.status(lugo).remaining().orElseThrow());

        advance(VULNERABILITY);
        assertEquals(SiegeManager.Phase.RECOVERING, sieges.status(lugo).phase());
        assertEquals(Duration.ofSeconds(COOLDOWN), sieges.status(lugo).remaining().orElseThrow());

        advance(COOLDOWN);
        assertEquals(SiegeManager.Phase.NONE, sieges.status(lugo).phase());
    }

    @Test
    void enRecuperacionConTemporizadorNoSeToca() {
        cities.setState(lugo, CityState.AT_WAR, StateChange.Cause.SYSTEM);
        recovery.start(lugo, SiegeEnded.Result.DEFENDERS_WIN);

        sieges.recoverAfterRestart();

        assertEquals(CityState.RECOVERING, state());
        assertEquals(Duration.ofSeconds(COOLDOWN), timers.remaining("recovery:" + lugo).orElseThrow());
    }
}
