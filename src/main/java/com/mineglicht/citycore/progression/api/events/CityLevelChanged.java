package com.mineglicht.citycore.progression.api.events;

import java.util.UUID;

import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

/**
 * Se lanza cuando cambia el nivel de una ciudad. SYS-01 lo escucha para
 * actualizar los límites del territorio. El stub de Alpha nunca lo lanza.
 */
public class CityLevelChanged extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final UUID cityId;
    private final int oldLevel;
    private final int newLevel;

    public CityLevelChanged(UUID cityId, int oldLevel, int newLevel) {
        this.cityId = cityId;
        this.oldLevel = oldLevel;
        this.newLevel = newLevel;
    }

    public UUID getCityId() {
        return cityId;
    }

    public int getOldLevel() {
        return oldLevel;
    }

    public int getNewLevel() {
        return newLevel;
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
