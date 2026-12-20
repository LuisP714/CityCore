package com.mineglicht.citycore.cities.api;

import java.util.Locale;
import java.util.Optional;

/** Estado general de una ciudad. Solo SYS-01 lo cambia (ver CityService#setState). */
public enum CityState {
    ACTIVE("Activa", "activa"),
    AT_WAR("En guerra", "en-guerra"),
    RECOVERING("En recuperación", "en-recuperacion"),
    INACTIVE("Inactiva", "inactiva"),
    BLOCKED("Bloqueada", "bloqueada");

    private final String displayName;
    private final String commandName;

    CityState(String displayName, String commandName) {
        this.displayName = displayName;
        this.commandName = commandName;
    }

    /** Nombre para mostrar a los jugadores ("En recuperación"). */
    public String getDisplayName() {
        return displayName;
    }

    /** Nombre para escribir en comandos ("en-recuperacion"). */
    public String getCommandName() {
        return commandName;
    }

    /** Busca un estado por su nombre de comando, sin distinguir mayúsculas. */
    public static Optional<CityState> fromCommandName(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        for (CityState state : values()) {
            if (state.commandName.equals(lower)) {
                return Optional.of(state);
            }
        }
        return Optional.empty();
    }
}
