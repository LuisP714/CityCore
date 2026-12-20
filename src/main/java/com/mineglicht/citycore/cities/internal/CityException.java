package com.mineglicht.citycore.cities.internal;

import java.util.Arrays;

/**
 * Una operación de ciudad no se pudo hacer por una regla del juego (nombre
 * repetido, límite de ciudades...).
 *
 * No lleva el texto, sino la clave del mensaje en messages.yml y sus valores:
 * el comando que la recibe lo traduce con MessageService. Así los servicios no
 * escriben frases y todos los textos se pueden personalizar.
 */
public class CityException extends RuntimeException {

    private final String key;
    private final Object[] placeholders;

    /**
     * @param key          clave en messages.yml, por ejemplo "territory.conflict"
     * @param placeholders pares nombre, valor: ("city", "Lugo")
     */
    public CityException(String key, Object... placeholders) {
        super(key + (placeholders.length == 0 ? "" : " " + Arrays.toString(placeholders)));
        if (placeholders.length % 2 != 0) {
            throw new IllegalArgumentException("Los valores del mensaje van por pares nombre, valor.");
        }
        this.key = key;
        this.placeholders = placeholders.clone();
    }

    public String getKey() {
        return key;
    }

    public Object[] getPlaceholders() {
        return placeholders.clone();
    }
}
