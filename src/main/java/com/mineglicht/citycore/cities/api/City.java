package com.mineglicht.citycore.cities.api;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Datos de una ciudad, de solo lectura. Para cambiarlos se usa CityService:
 * cada cambio crea una copia nueva (los métodos with...), así nadie puede
 * modificar una ciudad sin pasar por SYS-01.
 *
 * @param id              identificador que nunca cambia
 * @param name            nombre visible ("La Rinconada")
 * @param key             clave para comandos ("la-rinconada")
 * @param specialization  etiqueta libre, o null si no tiene
 * @param pendingDeletion true si tiene una eliminación en curso o incompleta
 */
public record City(UUID id, String name, String key, Instant createdAt, CityState state,
                   CityLocation spawn, String specialization, boolean pendingDeletion) {

    public Optional<String> getSpecialization() {
        return Optional.ofNullable(specialization);
    }

    public City withState(CityState newState) {
        return new City(id, name, key, createdAt, newState, spawn, specialization, pendingDeletion);
    }

    public City withSpawn(CityLocation newSpawn) {
        return new City(id, name, key, createdAt, state, newSpawn, specialization, pendingDeletion);
    }

    public City withSpecialization(String newSpecialization) {
        return new City(id, name, key, createdAt, state, spawn, newSpecialization, pendingDeletion);
    }

    public City withPendingDeletion(boolean pending) {
        return new City(id, name, key, createdAt, state, spawn, specialization, pending);
    }
}
