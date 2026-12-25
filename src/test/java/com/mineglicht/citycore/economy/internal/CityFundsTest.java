package com.mineglicht.citycore.economy.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
import com.mineglicht.citycore.economy.api.ChargeResult;

/** Fondos de las ciudades (paso 6.3): CityFundService, donaciones y cierre al eliminar. */
class CityFundsTest {

    private static final Logger LOGGER = Logger.getLogger("CityFundsTest");
    private static final UUID ANA = UUID.randomUUID();
    private static final UUID LUGO = UUID.randomUUID();

    @TempDir
    Path folder;

    private DatabaseProvider database;
    private final CoinRepository repository = new CoinRepository();
    private CoinLedger ledger;
    private CityFundService funds;
    private AsyncSaver saver;

    @BeforeEach
    void setUp() {
        database = new DatabaseProvider(folder.resolve("test.db"), LOGGER);
        database.open();
        new MigrationRunner(database).migrate(CoinRepository.MODULE_ID, CoinRepository.MIGRATIONS).join();
        ledger = new CoinLedger(repository);
        saver = new AsyncSaver(database, LOGGER, Runnable::run);
        saver.register("economy", ledger);
        ledger.load(Map.of(), Map.of(), Optional.empty(), 10_000);
        ledger.openAccount(ANA, 0, 1000); // Ana tiene 1000; el tesoro, 9000
        funds = new CityFundService(ledger, LOGGER);
    }

    @AfterEach
    void tearDown() {
        database.close();
    }

    @Test
    void unaCiudadEmpiezaConElFondoVacio() {
        assertEquals(0, funds.getBalance(LUGO));
        assertFalse(ledger.hasFund(LUGO));
        assertEquals(ChargeResult.INSUFFICIENT_FUNDS, funds.charge(LUGO, 1, "expansión"));
    }

    @Test
    void cobrarVaDelFondoAlTesoroYDevolverAlReves() {
        ledger.treasuryToFund(LUGO, 5000);
        assertEquals(ChargeResult.OK, funds.charge(LUGO, 4000, "expansión"));
        assertEquals(1000, funds.getBalance(LUGO));
        assertEquals(9000 - 5000 + 4000, ledger.treasury());
        funds.refund(LUGO, 4000);
        assertEquals(5000, funds.getBalance(LUGO));
        assertTrue(ledger.audit().balanced());
    }

    @Test
    void sinFondosNoSeCobraNada() {
        ledger.treasuryToFund(LUGO, 100);
        assertEquals(ChargeResult.INSUFFICIENT_FUNDS, funds.charge(LUGO, 101, "expansión"));
        assertEquals(100, funds.getBalance(LUGO));
        assertEquals(8900, ledger.treasury());
    }

    @Test
    void unCiudadanoDonaAlFondo() {
        assertTrue(ledger.donate(ANA, LUGO, 300));
        assertEquals(700, ledger.balance(ANA));
        assertEquals(300, ledger.fund(LUGO));
        assertFalse(ledger.donate(ANA, LUGO, 701), "No puede donar más de lo que tiene");
        assertEquals(700, ledger.balance(ANA));
        assertTrue(ledger.audit().balanced());
    }

    @Test
    void alEliminarLaCiudadElFondoVuelveAlTesoro() {
        ledger.donate(ANA, LUGO, 300);
        EconomyDataParticipant participant = new EconomyDataParticipant(ledger, LOGGER);
        assertFalse(participant.verify(LUGO).join());

        participant.deleteCityData(LUGO).join();
        assertTrue(participant.verify(LUGO).join());
        assertEquals(9300, ledger.treasury());
        assertEquals(0, ledger.fund(LUGO));
        assertTrue(ledger.audit().balanced());
    }

    @Test
    void elFondoSeGuardaYSeBorraDeLaBaseDeDatos() {
        ledger.donate(ANA, LUGO, 300);
        saver.saveNow().join();
        assertEquals(Map.of(LUGO, 300L), database.submit(repository::loadFunds).join());

        ledger.closeFund(LUGO);
        saver.saveNow().join();
        assertEquals(Map.of(), database.submit(repository::loadFunds).join());
        CoinRepository.Treasury treasury = database.submit(repository::loadTreasury).join().orElseThrow();
        assertEquals(9300, treasury.balance());
    }

    @Test
    void siFallaElGuardadoDeUnCierreSeVuelveABorrar() {
        ledger.donate(ANA, LUGO, 300);
        saver.saveNow().join();
        ledger.closeFund(LUGO);
        ledger.snapshot();
        ledger.onSaveFailed();
        saver.saveNow().join();
        assertEquals(Map.of(), database.submit(repository::loadFunds).join());
    }
}
