package com.mineglicht.citycore.jp.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

import org.bukkit.event.Event;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.mineglicht.citycore.core.storage.AsyncSaver;
import com.mineglicht.citycore.core.storage.DatabaseProvider;
import com.mineglicht.citycore.core.storage.MigrationRunner;
import com.mineglicht.citycore.jp.api.SpendResult;
import com.mineglicht.citycore.jp.api.events.JpChanged;

class JpServiceImplTest {

    private static final Logger LOGGER = Logger.getLogger("JpServiceImplTest");
    private static final UUID ANA = UUID.randomUUID();
    private static final UUID LUIS = UUID.randomUUID();

    @TempDir
    Path folder;

    private DatabaseProvider database;
    private final JpRepository repository = new JpRepository();
    private final List<Event> events = new ArrayList<>();
    private JpServiceImpl jp;
    private AsyncSaver saver;

    @BeforeEach
    void setUp() {
        database = new DatabaseProvider(folder.resolve("test.db"), LOGGER);
        database.open();
        new MigrationRunner(database).migrate(JpRepository.MODULE_ID, JpRepository.MIGRATIONS).join();
        jp = newService();
        jp.putLoaded(new JpRepository.Row(ANA, 10, 10));
    }

    @AfterEach
    void tearDown() {
        database.close();
    }

    private JpServiceImpl newService() {
        JpServiceImpl service = new JpServiceImpl(repository, events::add);
        saver = new AsyncSaver(database, LOGGER, Runnable::run);
        saver.register("jp", service);
        return service;
    }

    @Test
    void sumarYGastar() {
        jp.add(ANA, 5, "prueba");
        assertEquals(15, jp.getBalance(ANA));
        assertEquals(SpendResult.OK, jp.spend(ANA, 15, "prueba"));
        assertEquals(0, jp.getBalance(ANA));
    }

    @Test
    void gastarSinSaldoNoCambiaNada() {
        assertEquals(SpendResult.INSUFFICIENT, jp.spend(ANA, 11, "prueba"));
        assertEquals(10, jp.getBalance(ANA));
        assertTrue(events.isEmpty());
    }

    @Test
    void requisitos() {
        assertTrue(jp.meets(ANA, 10));
        assertFalse(jp.meets(ANA, 11));
        assertTrue(jp.meets(ANA, 0));
    }

    @Test
    void cantidadesNegativasNoSeAceptan() {
        assertThrows(IllegalArgumentException.class, () -> jp.add(ANA, -1, "x"));
        assertThrows(IllegalArgumentException.class, () -> jp.spend(ANA, -1, "x"));
        assertThrows(IllegalArgumentException.class, () -> jp.set(ANA, -1, "x"));
    }

    @Test
    void jugadorNoCargado() {
        assertFalse(jp.isLoaded(LUIS));
        assertThrows(IllegalStateException.class, () -> jp.getBalance(LUIS));
        assertThrows(IllegalStateException.class, () -> jp.add(LUIS, 1, "x"));
    }

    @Test
    void lanzaJpChangedSoloSiCambia() {
        jp.add(ANA, 3, "minería");
        jp.add(ANA, 0, "nada");
        assertEquals(1, events.size());
        JpChanged event = assertInstanceOf(JpChanged.class, events.getFirst());
        assertEquals(10, event.getOldBalance());
        assertEquals(13, event.getNewBalance());
        assertEquals("minería", event.getReason());
    }

    @Test
    void sumaSaturadaNoDaLaVuelta() {
        jp.set(ANA, Long.MAX_VALUE - 1, "x");
        jp.add(ANA, 5, "x");
        assertEquals(Long.MAX_VALUE, jp.getBalance(ANA));
    }

    @Test
    void quitarNoBajaDeCero() {
        assertEquals(10, jp.take(ANA, 25, "admin"));
        assertEquals(0, jp.getBalance(ANA));
    }

    @Test
    void laCargaNoPisaLoQueHayEnMemoria() {
        jp.add(ANA, 5, "x"); // 15 en memoria, aún sin guardar
        jp.putLoaded(new JpRepository.Row(ANA, 10, 10)); // una lectura vieja de la base de datos
        assertEquals(15, jp.getBalance(ANA));
    }

    @Test
    void seGuardaYSeVuelveALeer() {
        jp.add(ANA, 5, "x");
        jp.putLoaded(JpRepository.Row.empty(LUIS));
        jp.set(LUIS, 7, "x");
        saver.saveNow().join();

        assertEquals(new JpRepository.Row(ANA, 15, 15), database.submit(c -> repository.load(c, ANA)).join());
        Map<UUID, JpRepository.Row> both = database.submit(c -> repository.loadMany(c, List.of(ANA, LUIS))).join();
        assertEquals(Map.of(ANA, new JpRepository.Row(ANA, 15, 15), LUIS, new JpRepository.Row(LUIS, 7, 0)), both);
        UUID nobody = UUID.randomUUID();
        assertEquals(JpRepository.Row.empty(nobody), database.submit(c -> repository.load(c, nobody)).join(),
                "Sin fila = 0 JP y 0 ganados");
    }

    // ---------- Total ganado (paso 6.0) ----------

    @Test
    void sumarSubeElSaldoYElTotal() {
        jp.add(ANA, 5, "minería");
        assertEquals(15, jp.getBalance(ANA));
        assertEquals(15, jp.getTotalEarned(ANA));
    }

    @Test
    void gastarNoBajaElTotal() {
        jp.add(ANA, 5, "minería");
        jp.spend(ANA, 12, "picar diamante");
        assertEquals(3, jp.getBalance(ANA));
        assertEquals(15, jp.getTotalEarned(ANA));
    }

    @Test
    void lasCorreccionesDelAdminNoTocanElTotal() {
        jp.set(ANA, 500, "admin");
        assertEquals(10, jp.getTotalEarned(ANA), "set no son JP ganados");
        jp.take(ANA, 400, "admin");
        assertEquals(10, jp.getTotalEarned(ANA), "take no baja el historial");
        assertEquals(100, jp.getBalance(ANA));
    }

    @Test
    void conElSaldoAlMaximoElTotalSigueSubiendoSinEvento() {
        jp.set(ANA, Long.MAX_VALUE, "x");
        events.clear();
        jp.add(ANA, 5, "x");
        assertEquals(15, jp.getTotalEarned(ANA));
        assertTrue(events.isEmpty(), "El saldo no cambió: no hay JpChanged");
        assertTrue(jp.snapshot() != null, "Pero el total sí se guarda");
    }

    @Test
    void totalDeUnJugadorNoCargado() {
        assertThrows(IllegalStateException.class, () -> jp.getTotalEarned(LUIS));
    }

    @Test
    void laMigracionDosDejaLosSaldosAnterioresConTotalCero() {
        // Una base de datos con solo la migración 1 y un saldo guardado, como antes del paso 6.0.
        DatabaseProvider old = new DatabaseProvider(folder.resolve("old.db"), LOGGER);
        old.open();
        try {
            MigrationRunner runner = new MigrationRunner(old);
            runner.migrate(JpRepository.MODULE_ID, JpRepository.MIGRATIONS.subList(0, 1)).join();
            old.execute(c -> {
                try (var s = c.createStatement()) {
                    s.executeUpdate("INSERT INTO jp_balances (player_id, balance) VALUES ('" + ANA + "', 42)");
                }
            }).join();
            runner.migrate(JpRepository.MODULE_ID, JpRepository.MIGRATIONS).join();
            assertEquals(new JpRepository.Row(ANA, 42, 0), old.submit(c -> repository.load(c, ANA)).join());
        } finally {
            old.close();
        }
    }

    @Test
    void sinCambiosNoSeEscribe() {
        assertEquals(null, jp.snapshot(), "Cargar un saldo no es un cambio");
    }

    @Test
    void siFallaElGuardadoSeReintenta() {
        jp.add(ANA, 1, "x");
        jp.snapshot();
        jp.onSaveFailed();
        assertTrue(jp.snapshot() != null, "Vuelve a estar pendiente");
    }

    @Test
    void losTotalesDeVariosJugadoresMezclanMemoriaYBaseDeDatos() {
        UUID nuevo = UUID.randomUUID();
        database.execute(c -> repository.saveAll(c, List.of(new JpRepository.Row(LUIS, 5, 900)))).join();
        JpServiceImpl withDatabase = new JpServiceImpl(repository, events::add,
                ids -> database.submit(c -> repository.loadMany(c, ids)));
        withDatabase.putLoaded(new JpRepository.Row(ANA, 10, 40));

        Map<UUID, Long> totals = withDatabase.loadTotalsEarned(List.of(ANA, LUIS, nuevo)).join();

        assertEquals(Map.of(ANA, 40L, LUIS, 900L, nuevo, 0L), totals);
        assertTrue(withDatabase.isLoaded(LUIS), "Los leídos quedan cargados");
    }

    @Test
    void siTodosEstanCargadosNoSeLeeLaBaseDeDatos() {
        Map<UUID, Long> totals = jp.loadTotalsEarned(List.of(ANA)).join(); // jp no tiene acceso a la base de datos
        assertEquals(Map.of(ANA, 10L), totals);
    }
}
