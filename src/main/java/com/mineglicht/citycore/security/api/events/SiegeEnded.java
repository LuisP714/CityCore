package com.mineglicht.citycore.security.api.events;

import java.util.UUID;

import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

/**
 * Se lanza (en el hilo principal) cuando un asedio termina con vencedor.
 * Un asedio cancelado (administrador o reinicio) lanza SiegeCancelled en su lugar.
 */
public class SiegeEnded extends Event {

    /** Quién ganó el asedio. */
    public enum Result {
        /** Mataron al Gólem principal antes de que terminara el temporizador de ataque. */
        ATTACKERS_WIN,
        /** El temporizador de ataque terminó con el Gólem principal vivo. */
        DEFENDERS_WIN
    }

    private static final HandlerList HANDLERS = new HandlerList();

    private final UUID cityId;
    private final Result result;

    public SiegeEnded(UUID cityId, Result result) {
        this.cityId = cityId;
        this.result = result;
    }

    /** Ciudad asediada. */
    public UUID getCityId() {
        return cityId;
    }

    public Result getResult() {
        return result;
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
