package com.mineglicht.citycore.cities.internal;

import static com.mineglicht.citycore.cities.api.CityState.ACTIVE;
import static com.mineglicht.citycore.cities.api.CityState.AT_WAR;
import static com.mineglicht.citycore.cities.api.CityState.BLOCKED;
import static com.mineglicht.citycore.cities.api.CityState.INACTIVE;
import static com.mineglicht.citycore.cities.api.CityState.RECOVERING;

import com.mineglicht.citycore.cities.api.CityState;
import com.mineglicht.citycore.cities.api.StateChange;

/**
 * Transiciones de estado permitidas (especificación, "Reglas de los cambios de estado").
 *
 * - SYSTEM (SYS-04): solo el ciclo de guerra, Activa → En guerra → En recuperación → Activa,
 *   y En guerra → Activa si el asedio se cancela sin vencedor (reinicio del servidor, paso 5.6).
 * - ADMIN: Inactiva o Bloqueada desde cualquier estado; desde Inactiva o Bloqueada,
 *   a Activa, Inactiva o Bloqueada. Nunca a En guerra ni En recuperación.
 */
public final class CityStateMachine {

    private CityStateMachine() {
    }

    /** true si se permite pasar de from a to con esa causa (from y to distintos). */
    public static boolean isAllowed(CityState from, CityState to, StateChange.Cause cause) {
        if (from == to) {
            return false;
        }
        return switch (cause) {
            case SYSTEM -> (from == ACTIVE && to == AT_WAR)
                    || (from == AT_WAR && to == RECOVERING)
                    || (from == AT_WAR && to == ACTIVE) // asedio cancelado sin vencedor

                    || (from == RECOVERING && to == ACTIVE);
            case ADMIN -> isAdministrative(to)
                    || (to == ACTIVE && isAdministrative(from));
        };
    }

    /** Inactiva y Bloqueada: los estados que pone un administrador y tienen prioridad. */
    public static boolean isAdministrative(CityState state) {
        return state == INACTIVE || state == BLOCKED;
    }

    /** Estados en los que la ciudad acepta ciudadanos nuevos. */
    public static boolean acceptsCitizens(CityState state) {
        return state == ACTIVE || state == RECOVERING;
    }
}
