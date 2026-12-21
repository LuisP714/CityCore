package com.mineglicht.citycore.citizenship.api;

import java.util.Set;
import java.util.UUID;

import com.mineglicht.citycore.cities.api.CitizenLookup;

/**
 * API de SYS-02 para los demás módulos. Se obtiene del ServiceRegistry.
 * Todos los métodos se llaman en el hilo principal.
 *
 * Amplía CitizenLookup (getCityOf, countCitizens), que es lo que necesita SYS-01:
 * el mismo objeto se registra con las dos interfaces.
 *
 * Asignar y quitar ciudad no está aquí: solo lo hace el propio módulo (GUI de
 * selección y comandos de administración), igual que la expansión en SYS-01.
 */
public interface CitizenshipService extends CitizenLookup {

    /** Ciudadanos de la ciudad (copia de solo lectura; vacía si no tiene). */
    Set<UUID> getCitizens(UUID cityId);

    /**
     * true si el jugador ha pertenecido alguna vez a una ciudad, la tenga ahora o no.
     * Un jugador que nunca tuvo ciudad está en la fase inicial (paso 4.2).
     */
    boolean hasHadCity(UUID playerId);
}
