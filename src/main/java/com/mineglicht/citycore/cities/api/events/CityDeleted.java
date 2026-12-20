package com.mineglicht.citycore.cities.api.events;

import java.util.UUID;

import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

/**
 * Se lanza (en el hilo principal) cuando una ciudad se ha eliminado por completo:
 * todos los módulos borraron y verificaron sus datos.
 */
public class CityDeleted extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final UUID cityId;
    private final String name;

    public CityDeleted(UUID cityId, String name) {
        this.cityId = cityId;
        this.name = name;
    }

    public UUID getCityId() {
        return cityId;
    }

    /** Nombre que tenía la ciudad. */
    public String getName() {
        return name;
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
