package com.mineglicht.citycore.cities.api.events;

import java.util.UUID;

import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

import com.mineglicht.citycore.cities.api.CityState;
import com.mineglicht.citycore.cities.api.StateChange;

/**
 * Se lanza (en el hilo principal) después de cambiar el estado de una ciudad.
 * SYS-04 lo escucha: si la ciudad pasa a Inactiva o Bloqueada, cancela el asedio.
 */
public class CityStateChanged extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final UUID cityId;
    private final CityState oldState;
    private final CityState newState;
    private final StateChange.Cause cause;

    public CityStateChanged(UUID cityId, CityState oldState, CityState newState, StateChange.Cause cause) {
        this.cityId = cityId;
        this.oldState = oldState;
        this.newState = newState;
        this.cause = cause;
    }

    public UUID getCityId() {
        return cityId;
    }

    public CityState getOldState() {
        return oldState;
    }

    public CityState getNewState() {
        return newState;
    }

    public StateChange.Cause getCause() {
        return cause;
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
