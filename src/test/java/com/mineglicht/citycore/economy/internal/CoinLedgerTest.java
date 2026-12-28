package com.mineglicht.citycore.economy.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Logger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.mineglicht.citycore.core.storage.AsyncSaver;
import com.mineglicht.citycore.core.storage.DatabaseProvider;
import com.mineglicht.citycore.core.storage.MigrationRunner;

class CoinLedgerTest {

    private static final Logger LOGGER = Logger.getLogger("CoinLedgerTest");
    private static final UUID ANA = UUID.randomUUID();
    private static final UUID LUIS = UUID.randomUUID();

    @TempDir
    Path folder;

    private DatabaseProvider database;
    private final CoinRepository repository = new CoinRepository();
    private CoinLedger ledger;
    private AsyncSaver saver;

    @BeforeEach
    void setUp() {
        database = new DatabaseProvider(folder.resolve("test.db"), LOGGER);
        database.open();
        new MigrationRunner(database).migrate(CoinRepository.MODULE_ID, CoinRepository.MIGRATIONS).join();
        ledger = newLedger();
        ledger.load(Map.of(), Map.of(), Optional.empty(), 1000);
    }

    @AfterEach
    void tearDown() {
        database.close();
    }

    private CoinLedger newLedger() {
        CoinLedger result = new CoinLedger(repository);
        saver = new AsyncSaver(database, LOGGER, Runnable::run);
        saver.register("economy", result);
        return result;
    }

    @Test
    void elPrimerArranqueCreaElTesoroConLaBase() {
        assertEquals(1000, ledger.treasury());
        assertEquals(1000, ledger.totalIssued());
        assertTrue(ledger.audit().balanced());
    }

    @Test
    void unJugadorNuevoSumaAlTesoroYRecibeElSaldoInicial() {
        assertEquals(Optional.of(500L), ledger.openAccount(ANA, 20000, 500));
        assertEquals(500, ledger.balance(ANA));
        assertEquals(1000 + 20000 - 500, ledger.treasury());
        assertEquals(21000, ledger.totalIssued());
        assertTrue(ledger.audit().balanced());
    }

    @Test
    void laCuentaSoloSeAbreUnaVez() {
        ledger.openAccount(ANA, 20000, 500);
        assertEquals(Optional.empty(), ledger.openAccount(ANA, 20000, 500));
        assertEquals(21000, ledger.totalIssued(), "No se emite dinero dos veces");
    }

    @Test
    void siElTesoroNoAlcanzaRecibeLoQueQuede() {
        ledger.load(Map.of(), Map.of(), Optional.empty(), 0);
        assertEquals(Optional.of(100L), ledger.openAccount(ANA, 100, 500));
        assertEquals(0, ledger.treasury(), "El tesoro nunca queda negativo");
        assertTrue(ledger.audit().balanced());
    }

    @Test
    void pagarDelTesoroEsTodoONada() {
        ledger.openAccount(ANA, 0, 0);
        assertFalse(ledger.payFromTreasury(ANA, 1001));
        assertEquals(0, ledger.balance(ANA));
        assertTrue(ledger.payFromTreasury(ANA, 1000));
        assertEquals(1000, ledger.balance(ANA));
        assertEquals(0, ledger.treasury());
        assertTrue(ledger.audit().balanced());
    }

    @Test
    void cobrarParaElTesoroEsTodoONada() {
        ledger.openAccount(ANA, 0, 300);
        assertFalse(ledger.payToTreasury(ANA, 301));
        assertTrue(ledger.payToTreasury(ANA, 300));
        assertEquals(0, ledger.balance(ANA));
        assertEquals(1000, ledger.treasury());
        assertTrue(ledger.audit().balanced());
    }

    @Test
    void sinCuentaNoSeMueveDinero() {
        assertFalse(ledger.hasAccount(LUIS));
        assertEquals(0, ledger.balance(LUIS));
        assertThrows(IllegalStateException.class, () -> ledger.payFromTreasury(LUIS, 1));
        assertThrows(IllegalArgumentException.class, () -> ledger.openAccount(LUIS, -1, 0));
    }

    @Test
    void laComprobacionDetectaUnDescuadre() {
        ledger.load(Map.of(ANA, 50L), Map.of(), Optional.of(new CoinRepository.Treasury(1000, 1000)), 0);
        CoinLedger.Audit audit = ledger.audit();
        assertFalse(audit.balanced());
        assertEquals(50, audit.difference());
    }

    @Test
    void seGuardaYSeVuelveALeer() {
        ledger.openAccount(ANA, 20000, 500);
        ledger.openAccount(LUIS, 20000, 500);
        ledger.payFromTreasury(ANA, 100);
        saver.saveNow().join();

        assertEquals(Map.of(ANA, 600L, LUIS, 500L), database.submit(repository::loadBalances).join());
        CoinRepository.Treasury treasury = database.submit(repository::loadTreasury).join().orElseThrow();
        assertEquals(new CoinRepository.Treasury(ledger.treasury(), 41000), treasury);

        CoinLedger reloaded = newLedger();
        reloaded.load(database.submit(repository::loadBalances).join(), database.submit(repository::loadFunds).join(),
                Optional.of(treasury), 999_999);
        assertEquals(ledger.treasury(), reloaded.treasury(), "La base solo cuenta la primera vez");
        assertTrue(reloaded.audit().balanced());
    }

    @Test
    void sinCambiosNoSeEscribeYSiFallaSeReintenta() {
        saver.saveNow().join(); // el tesoro recién creado
        assertNull(ledger.snapshot(), "Nada pendiente");
        ledger.openAccount(ANA, 0, 10);
        ledger.snapshot();
        ledger.onSaveFailed();
        assertTrue(ledger.snapshot() != null, "Vuelve a estar pendiente");
    }
}
