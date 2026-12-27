package com.mineglicht.citycore.economy.internal;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;

import com.mineglicht.citycore.core.storage.DatabaseProvider;

/**
 * GLICHTMINES (GM): la moneda que se compra con dinero real en la tienda web.
 *
 * - Va aparte de los GLICHTCOINS: no sale del tesoro, no entra en la cuenta de
 *   "el dinero cuadra", no está en Vault y no se cambia por GLICHTCOINS.
 * - Solo los crea la tienda web (/cc gm give desde la consola). Pueden ser
 *   infinitos: no intervienen en la economía del servidor.
 * - Los saldos viven en memoria (todos cargados al arrancar: se pueden entregar
 *   a jugadores desconectados), pero cada cambio se escribe enseguida en la base
 *   de datos, en su hilo, en vez de esperar al guardado por lotes: es dinero real
 *   y un apagón no debe hacer perder una compra.
 *
 * Los métodos son synchronized: así dos cambios seguidos llegan a la base de datos
 * en el mismo orden en que se hicieron (su hilo es uno solo y respeta el orden).
 */
public class PremiumLedger {

    private final CoinRepository repository;
    private final DatabaseProvider database;
    private final Logger logger;
    private final Map<UUID, Long> balances = new HashMap<>();

    public PremiumLedger(CoinRepository repository, DatabaseProvider database, Logger logger) {
        this.repository = repository;
        this.database = database;
        this.logger = logger;
    }

    /** Saldos leídos de la base de datos al arrancar. */
    public synchronized void load(Map<UUID, Long> loaded) {
        balances.clear();
        balances.putAll(loaded);
    }

    public synchronized long balance(UUID playerId) {
        return balances.getOrDefault(playerId, 0L);
    }

    /** Número de jugadores con saldo guardado (para el mensaje de arranque). */
    public synchronized int size() {
        return balances.size();
    }

    /**
     * Entrega GM a un jugador (aunque nunca haya entrado al servidor).
     *
     * @param amount 1 o más
     * @return el guardado en la base de datos (para las pruebas; el comando no lo espera)
     */
    public synchronized CompletableFuture<Void> give(UUID playerId, long amount) {
        requirePositive(amount);
        long current = balance(playerId);
        // Sin desbordar: más allá de Long.MAX_VALUE se queda en el máximo.
        long updated = current > Long.MAX_VALUE - amount ? Long.MAX_VALUE : current + amount;
        return set(playerId, updated);
    }

    /**
     * Quita GM a un jugador (devoluciones y contracargos), sin bajar de 0.
     *
     * @param amount 1 o más
     * @return lo que se quitó de verdad (menos que amount si no tenía tanto)
     */
    public synchronized long take(UUID playerId, long amount) {
        requirePositive(amount);
        long current = balance(playerId);
        long taken = Math.min(current, amount);
        if (taken > 0) {
            set(playerId, current - taken);
        }
        return taken;
    }

    private CompletableFuture<Void> set(UUID playerId, long balance) {
        balances.put(playerId, balance);
        return database.execute(connection -> repository.savePremium(connection, playerId, balance))
                .exceptionally(error -> {
                    // El saldo en memoria es el correcto: queda en la consola para corregirlo a mano.
                    logger.severe("Economía: no se pudo guardar el saldo de GLICHTMINES de " + playerId
                            + " (debería ser " + balance + "): " + error.getMessage());
                    return null;
                });
    }

    private static void requirePositive(long amount) {
        if (amount < 1) {
            throw new IllegalArgumentException("La cantidad de GLICHTMINES debe ser 1 o más: " + amount);
        }
    }
}
