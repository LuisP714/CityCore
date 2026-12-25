package com.mineglicht.citycore.economy.internal.vault;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.mineglicht.citycore.core.message.MessageService;
import com.mineglicht.citycore.economy.internal.CoinLedger;
import com.mineglicht.citycore.economy.internal.CoinRepository;

class VaultCoinsTest {

    private static final Logger LOGGER = Logger.getLogger("VaultCoinsTest");
    private static final UUID ANA = UUID.randomUUID();
    private static final UUID LUIS = UUID.randomUUID();
    private static final UUID NUEVO = UUID.randomUUID();   // jugador real sin cuenta todavía
    private static final UUID BANCO = UUID.randomUUID();   // cuenta de otro plugin, no es un jugador

    @TempDir
    Path folder;

    private CoinLedger ledger;
    private VaultCoins coins;

    @BeforeEach
    void setUp() {
        ledger = new CoinLedger(new CoinRepository()); // el repositorio no se usa: no se guarda nada
        ledger.load(Map.of(), Map.of(), Optional.empty(), 1000);
        ledger.openAccount(ANA, 0, 500);  // tesoro 500
        ledger.openAccount(LUIS, 0, 0);
        Set<UUID> realPlayers = Set.of(ANA, LUIS, NUEVO);
        coins = new VaultCoins(ledger, () -> 20000, () -> 500, realPlayers::contains, LOGGER);
    }

    @Test
    void cobrarVaAlTesoroYEsTodoONada() {
        VaultCoins.Result result = coins.withdraw(ANA, new BigDecimal("200"));
        assertTrue(result.success());
        assertEquals(300, result.balance());
        assertEquals(700, ledger.treasury());

        VaultCoins.Result failed = coins.withdraw(ANA, new BigDecimal("301"));
        assertFalse(failed.success());
        assertEquals("vault.insufficient-funds", failed.error());
        assertEquals(300, ledger.balance(ANA));
    }

    @Test
    void pagarSaleDelTesoroYFallaSiNoAlcanza() {
        assertTrue(coins.deposit(LUIS, new BigDecimal("500")).success());
        assertEquals(0, ledger.treasury());
        VaultCoins.Result failed = coins.deposit(LUIS, BigDecimal.ONE);
        assertFalse(failed.success());
        assertEquals("vault.treasury-empty", failed.error());
        assertTrue(ledger.audit().balanced());
    }

    @Test
    void unaVentaEntreJugadoresSiempreAlcanzaAunqueElTesoroEsteVacio() {
        coins.deposit(LUIS, new BigDecimal("500")); // tesoro a 0
        // Una tienda: cobra al comprador y paga al vendedor.
        assertTrue(coins.withdraw(ANA, new BigDecimal("120")).success());
        assertTrue(coins.deposit(LUIS, new BigDecimal("120")).success());
        assertEquals(380, ledger.balance(ANA));
        assertEquals(620, ledger.balance(LUIS));
        assertEquals(0, ledger.treasury());
        assertTrue(ledger.audit().balanced());
    }

    @Test
    void losDecimalesNuncaCreanDinero() {
        VaultCoins.Result charge = coins.withdraw(ANA, new BigDecimal("10.2"));
        assertEquals(11, charge.amount(), "Cobro hacia arriba");
        VaultCoins.Result payment = coins.deposit(LUIS, new BigDecimal("10.9"));
        assertEquals(10, payment.amount(), "Pago hacia abajo");
        assertTrue(ledger.audit().balanced());
        assertTrue(coins.has(ANA, new BigDecimal("489")));
        assertFalse(coins.has(ANA, new BigDecimal("489.1")), "Tiene 489: no le alcanza para 489.1 (serían 490)");
    }

    @Test
    void cantidadesInvalidasSeRechazan() {
        assertEquals("vault.negative", coins.withdraw(ANA, new BigDecimal("-1")).error());
        assertEquals("vault.negative", coins.deposit(ANA, null).error());
        assertFalse(coins.has(ANA, new BigDecimal("-5")));
        assertEquals(null, VaultCoins.fromDouble(Double.NaN));
        assertEquals("vault.no-account", coins.withdraw(BANCO, BigDecimal.ONE).error());
    }

    @Test
    void unJugadorRealCreadoPorOtroPluginRecibeSuCuentaNormal() {
        assertTrue(coins.createAccount(NUEVO));
        assertEquals(500, ledger.balance(NUEVO));
        assertEquals(1000 + 20000, ledger.totalIssued());
        assertFalse(coins.createAccount(NUEVO), "Ya existe");
    }

    @Test
    void unaCuentaQueNoEsDeUnJugadorSeCreaVaciaSinEmitirDinero() {
        assertTrue(coins.createAccount(BANCO));
        assertEquals(0, ledger.balance(BANCO));
        assertEquals(1000, ledger.totalIssued(), "No se emite dinero");
        assertTrue(ledger.audit().balanced());
    }

    @Test
    void cantidadesEnormesNoDesbordan() {
        assertEquals(Long.MAX_VALUE, VaultCoins.toCharge(new BigDecimal("1e30")));
        assertFalse(coins.withdraw(ANA, new BigDecimal("1e30")).success());
    }

    /** Todas las claves que usan VaultCoins y VaultText existen en el messages.yml del plugin. */
    @Test
    void lasClavesDeVaultEstanEnMessagesYml() {
        MessageService messages = new MessageService(folder.resolve("messages.yml"),
                () -> VaultCoinsTest.class.getResourceAsStream("/messages.yml"), LOGGER);
        messages.load();
        List<String> missing = new ArrayList<>();
        for (String key : List.of("currency.singular", "currency.plural", "currency.format", "vault.negative",
                "vault.no-account", "vault.insufficient-funds", "vault.treasury-empty", "vault.not-supported",
                "vault.unknown-currency")) {
            if (!messages.has(key)) {
                missing.add(key);
            }
        }
        assertEquals(List.of(), missing);
    }
}
