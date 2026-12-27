package com.mineglicht.citycore.economy.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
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

import com.mineglicht.citycore.core.storage.DatabaseProvider;
import com.mineglicht.citycore.core.storage.MigrationRunner;

class PremiumLedgerTest {

    private static final Logger LOGGER = Logger.getLogger("PremiumLedgerTest");
    private static final UUID ANA = UUID.randomUUID();

    @TempDir
    Path folder;

    private DatabaseProvider database;
    private final CoinRepository repository = new CoinRepository();
    private PremiumLedger premium;

    @BeforeEach
    void setUp() {
        database = new DatabaseProvider(folder.resolve("test.db"), LOGGER);
        database.open();
        new MigrationRunner(database).migrate(CoinRepository.MODULE_ID, CoinRepository.MIGRATIONS).join();
        premium = new PremiumLedger(repository, database, LOGGER);
        premium.load(Map.of());
    }

    @AfterEach
    void tearDown() {
        database.close();
    }

    /** Lo que hay guardado en la base de datos ahora (espera a que terminen los guardados pendientes). */
    private Map<UUID, Long> stored() {
        return database.submit(repository::loadPremium).join();
    }

    @Test
    void entregarSumaYSeGuardaAlMomento() {
        premium.give(ANA, 100).join();
        premium.give(ANA, 50).join();
        assertEquals(150, premium.balance(ANA));
        assertEquals(Map.of(ANA, 150L), stored(), "Cada cambio se escribe sin esperar al guardado por lotes");
    }

    @Test
    void retirarNuncaBajaDeCero() {
        premium.give(ANA, 30);
        assertEquals(30, premium.take(ANA, 100), "Solo se quita lo que tiene");
        assertEquals(0, premium.balance(ANA));
        assertEquals(Map.of(ANA, 0L), stored());
    }

    @Test
    void retirarSinSaldoNoEscribeNada() {
        assertEquals(0, premium.take(ANA, 10));
        assertTrue(stored().isEmpty());
    }

    @Test
    void lasCantidadesDebenSerPositivas() {
        assertThrows(IllegalArgumentException.class, () -> premium.give(ANA, 0));
        assertThrows(IllegalArgumentException.class, () -> premium.take(ANA, -5));
    }

    @Test
    void noDesbordaAlSumar() {
        premium.give(ANA, Long.MAX_VALUE - 1);
        premium.give(ANA, 10).join();
        assertEquals(Long.MAX_VALUE, premium.balance(ANA));
    }

    @Test
    void seCarganLosSaldosGuardados() {
        premium.give(ANA, 75).join();
        PremiumLedger reloaded = new PremiumLedger(repository, database, LOGGER);
        reloaded.load(stored());
        assertEquals(75, reloaded.balance(ANA));
    }

    @Test
    void noTocanLosGlichtcoinsNiElTesoro() {
        CoinLedger coins = new CoinLedger(repository);
        coins.load(Map.of(), Map.of(), Optional.empty(), 1000);
        premium.give(ANA, 500).join();
        assertEquals(1000, coins.treasury());
        assertEquals(1000, coins.totalIssued());
        assertTrue(coins.audit().balanced());
        assertEquals(0, coins.balance(ANA));
    }
}
