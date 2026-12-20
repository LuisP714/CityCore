package com.mineglicht.citycore.cities.api.events;

import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

import com.mineglicht.citycore.cities.api.City;

/** Se lanza (en el hilo principal) después de crear una ciudad. */
public class CityCreated extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final City city;

    public CityCreated(City city) {
        this.city = city;
    }

    public City getCity() {
        return city;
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
