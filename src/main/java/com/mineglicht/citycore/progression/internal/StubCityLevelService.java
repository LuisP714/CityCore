package com.mineglicht.citycore.progression.internal;

import java.util.UUID;

import com.mineglicht.citycore.progression.api.CityLevelService;

/** Stub de progresión para Alpha: todas las ciudades están en el nivel inicial. */
public class StubCityLevelService implements CityLevelService {

    /** "Nivel inicial 1" (especificación, SYS-01). No es un valor de ajuste: los niveles empiezan en 1. */
    static final int INITIAL_LEVEL = 1;

    @Override
    public int getLevel(UUID cityId) {
        return INITIAL_LEVEL;
    }
}
