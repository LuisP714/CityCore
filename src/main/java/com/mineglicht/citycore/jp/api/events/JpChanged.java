package com.mineglicht.citycore.jp.api.events;

import java.util.UUID;

import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

/** Se lanza (en el hilo principal) cada vez que cambia el saldo de JP de un jugador. No al cargarlo. */
public class JpChanged extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final UUID playerId;
    private final long oldBalance;
    private final long newBalance;
    private final String reason;

    public JpChanged(UUID playerId, long oldBalance, long newBalance, String reason) {
        this.playerId = playerId;
        this.oldBalance = oldBalance;
        this.newBalance = newBalance;
        this.reason = reason;
    }

    public UUID getPlayerId() {
        return playerId;
    }

    public long getOldBalance() {
        return oldBalance;
    }

    public long getNewBalance() {
        return newBalance;
    }

    /** Motivo indicado por quien hizo el cambio ("minería", "admin"...). */
    public String getReason() {
        return reason;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    /** Bukkit lo exige en todo evento. */
    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
