package com.mineglicht.citycore.security.api.events;

import java.util.UUID;

import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

/**
 * Se lanza (en el hilo principal) cuando un asedio se cancela sin vencedor:
 * un administrador puso la ciudad Inactiva o Bloqueada, o se reinició el servidor.
 * Los temporizadores ya están detenidos y las defensas restauradas.
 */
public class SiegeCancelled extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final UUID cityId;
    private final String reason;

    public SiegeCancelled(UUID cityId, String reason) {
        this.cityId = cityId;
        this.reason = reason;
    }

    /** Ciudad asediada. */
    public UUID getCityId() {
        return cityId;
    }

    /** Motivo indicado por quien lo canceló ("admin", "reinicio"...). */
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
