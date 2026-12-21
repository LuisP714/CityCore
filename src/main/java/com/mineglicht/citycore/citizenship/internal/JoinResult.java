package com.mineglicht.citycore.citizenship.internal;

/**
 * Resultado de intentar meter a un jugador en una ciudad. Es un dato, no una
 * frase: quien lo pide (GUI o comando) elige el mensaje de messages.yml.
 */
public enum JoinResult {
    /** Entró en la ciudad. */
    OK,
    /** La ciudad no existe. */
    CITY_NOT_FOUND,
    /** El jugador ya pertenece a una ciudad (esta u otra). */
    ALREADY_CITIZEN,
    /** La ciudad no tiene plaza (ciudadanos >= cities.capacity). */
    CITY_FULL,
    /** La ciudad no acepta ciudadanos por su estado (En guerra, Inactiva, Bloqueada) o porque se está eliminando. */
    CITY_NOT_ACCEPTING
}
