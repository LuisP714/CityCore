package com.mineglicht.citycore.security.api.events;

import java.util.UUID;

import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

/**
 * Se lanza (en el hilo principal) cuando empieza un asedio: un jugador no
 * ciudadano dañó un Gólem de una ciudad Activa, que ya pasó a En guerra.
 */
public class SiegeStarted extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final UUID cityId;
    private final UUID attackerId;

    public SiegeStarted(UUID cityId, UUID attackerId) {
        this.cityId = cityId;
        this.attackerId = attackerId;
    }

    /** Ciudad asediada. */
    public UUID getCityId() {
        return cityId;
    }

    /** Jugador que dio el primer golpe. */
    public UUID getAttackerId() {
        return attackerId;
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
