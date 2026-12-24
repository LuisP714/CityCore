package com.mineglicht.citycore.cities.territory.api.events;

import java.util.UUID;

import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

import com.mineglicht.citycore.cities.territory.api.Direction;
import com.mineglicht.citycore.cities.territory.api.Territory;

/**
 * Se lanza (en el hilo principal) después de una expansión completa:
 * cobrada, con la región de la ciudad ya ampliada y el territorio nuevo guardado en memoria.
 */
public class TerritoryExpanded extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final UUID cityId;
    private final Territory oldTerritory;
    private final Territory newTerritory;
    private final Direction direction;
    private final int blocks;

    public TerritoryExpanded(UUID cityId, Territory oldTerritory, Territory newTerritory, Direction direction,
                             int blocks) {
        this.cityId = cityId;
        this.oldTerritory = oldTerritory;
        this.newTerritory = newTerritory;
        this.direction = direction;
        this.blocks = blocks;
    }

    public UUID getCityId() {
        return cityId;
    }

    public Territory getOldTerritory() {
        return oldTerritory;
    }

    public Territory getNewTerritory() {
        return newTerritory;
    }

    public Direction getDirection() {
        return direction;
    }

    public int getBlocks() {
        return blocks;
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
