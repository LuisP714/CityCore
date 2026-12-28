package com.mineglicht.citycore.economy.internal;

import java.util.Optional;
import java.util.function.LongSupplier;
import java.util.logging.Logger;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

import com.mineglicht.citycore.core.message.MessageService;

/**
 * Abre la cuenta de GLICHTCOINS de cada jugador nuevo al entrar (una sola vez
 * en su vida): el tesoro suma treasury.per-new-player y le da starting-balance.
 * Los saldos ya están en memoria, así que es instantáneo.
 */
public class AccountListener implements Listener {

    private final CoinLedger ledger;
    private final LongSupplier perNewPlayer;
    private final LongSupplier startingBalance;
    private final MessageService messages;
    private final Logger logger;

    /** @param perNewPlayer y startingBalance: valores de economy.yml, leídos en cada uso */
    public AccountListener(CoinLedger ledger, LongSupplier perNewPlayer, LongSupplier startingBalance,
                           MessageService messages, Logger logger) {
        this.ledger = ledger;
        this.perNewPlayer = perNewPlayer;
        this.startingBalance = startingBalance;
        this.messages = messages;
        this.logger = logger;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent event) {
        open(event.getPlayer());
    }

    /** También se usa al arrancar, para los jugadores que ya estaban conectados. */
    public void open(Player player) {
        long starting = startingBalance.getAsLong();
        Optional<Long> given = ledger.openAccount(player.getUniqueId(), perNewPlayer.getAsLong(), starting);
        if (given.isEmpty()) {
            return; // ya tenía cuenta
        }
        logger.info("Economía: cuenta nueva para " + player.getName() + ", saldo inicial " + given.get()
                + " (tesoro: " + ledger.treasury() + ").");
        if (given.get() < starting) {
            logger.warning("Economía: el tesoro no alcanzó para el saldo inicial completo de " + player.getName()
                    + " (" + given.get() + " de " + starting + ").");
        }
        if (given.get() > 0) {
            messages.send(player, "money.welcome", "amount", given.get());
        }
    }
}
