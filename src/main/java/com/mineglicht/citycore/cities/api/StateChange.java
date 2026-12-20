package com.mineglicht.citycore.cities.api;

/** Tipos usados al cambiar el estado de una ciudad. */
public final class StateChange {

    private StateChange() {
    }

    /** Quién pide el cambio: las reglas son distintas para cada uno. */
    public enum Cause {
        /** SYS-04 (ciclo de guerra): Activa → En guerra → En recuperación → Activa. */
        SYSTEM,
        /** Un administrador: Inactiva o Bloqueada desde cualquier estado, y salir de ellas. */
        ADMIN
    }

    /** Resultado de CityService#setState. */
    public enum Result {
        CHANGED,
        /** La ciudad ya tenía ese estado: no se hizo nada. */
        NO_CHANGE,
        /** Esa transición no está permitida para esa causa. */
        INVALID_TRANSITION,
        CITY_NOT_FOUND,
        /** La ciudad está en eliminación. */
        BEING_DELETED
    }
}
