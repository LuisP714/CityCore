package com.mineglicht.citycore.cities.territory.internal;

import com.mineglicht.citycore.cities.territory.api.Territory;
import com.mineglicht.citycore.integration.region.RegionBounds;

/** La región de una ciudad (WorldGuard) es idéntica a su territorio. */
public final class TerritoryRegions {

    private TerritoryRegions() {
    }

    public static RegionBounds toBounds(Territory territory) {
        return new RegionBounds(territory.world(), territory.minX(), territory.maxX(),
                territory.minZ(), territory.maxZ());
    }
}
