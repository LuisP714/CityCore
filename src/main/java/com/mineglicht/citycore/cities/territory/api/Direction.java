package com.mineglicht.citycore.cities.territory.api;

/**
 * Dirección cardinal hacia la que avanza un lado del territorio.
 * En Minecraft el norte es -Z, el sur +Z, el oeste -X y el este +X.
 */
public enum Direction {

    NORTH("norte"),
    SOUTH("sur"),
    EAST("este"),
    WEST("oeste");

    private final String displayName;

    Direction(String displayName) {
        this.displayName = displayName;
    }

    /** Nombre para los mensajes: "norte", "sur"... */
    public String getDisplayName() {
        return displayName;
    }
}
