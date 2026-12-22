package com.mineglicht.citycore.security.internal;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import com.mineglicht.citycore.integration.residence.RegionBounds;
import com.mineglicht.citycore.integration.residence.ResidenceAdapter;

/** ResidenceAdapter falso para las pruebas de security: solo apunta la protección de cada ciudad. */
public class FakeResidence implements ResidenceAdapter {

    /** Última protección pedida para cada ciudad (sin entrada: nunca se tocó). */
    public final Map<UUID, Boolean> protection = new HashMap<>();

    @Override
    public boolean createRegion(UUID cityId, RegionBounds bounds) {
        return true;
    }

    @Override
    public boolean resizeRegion(UUID cityId, RegionBounds bounds) {
        return true;
    }

    @Override
    public boolean deleteRegion(UUID cityId) {
        return true;
    }

    @Override
    public boolean setProtection(UUID cityId, boolean enabled) {
        protection.put(cityId, enabled);
        return true;
    }

    @Override
    public boolean hasRegion(UUID cityId) {
        return true;
    }
}
