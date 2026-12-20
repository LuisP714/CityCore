package com.mineglicht.citycore.cities.territory.internal;

import com.mineglicht.citycore.cities.territory.api.Territory;
import com.mineglicht.citycore.integration.residence.RegionBounds;

/** La región de Residence de una ciudad es idéntica a su territorio. */
public final class TerritoryRegions {

    private TerritoryRegions() {
    }

    public static RegionBounds toBounds(Territory territory) {
        return new RegionBounds(territory.world(), territory.minX(), territory.maxX(),
                territory.minZ(), territory.maxZ());
    }
}
