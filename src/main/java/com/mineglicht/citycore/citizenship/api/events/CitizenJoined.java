package com.mineglicht.citycore.citizenship.api.events;

import java.util.UUID;

import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

/** Se lanza (en el hilo principal) después de que un jugador entra en una ciudad. */
public class CitizenJoined extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final UUID playerId;
    private final UUID cityId;
    private final String reason;

    public CitizenJoined(UUID playerId, UUID cityId, String reason) {
        this.playerId = playerId;
        this.cityId = cityId;
        this.reason = reason;
    }

    public UUID getPlayerId() {
        return playerId;
    }

    public UUID getCityId() {
        return cityId;
    }

    /** Motivo indicado por quien hizo el cambio ("selección", "admin"...). */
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
