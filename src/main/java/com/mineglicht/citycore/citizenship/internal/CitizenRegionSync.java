package com.mineglicht.citycore.citizenship.internal;

import java.util.UUID;
import java.util.logging.Logger;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

import com.mineglicht.citycore.citizenship.api.events.CitizenJoined;
import com.mineglicht.citycore.citizenship.api.events.CitizenRemoved;
import com.mineglicht.citycore.integration.region.CityRegionAdapter;

/**
 * Mantiene a los ciudadanos como miembros de la región de su ciudad (WorldGuard)
 * (paso 4.5), para que puedan construir en ella:
 * - CitizenJoined → addMember en la región de la ciudad.
 * - CitizenRemoved → removeMember en la región de la ciudad que deja.
 * - Al arrancar (syncAll) → addMember para todos los ciudadanos actuales: cubre a los
 *   que entraron antes de existir esto y las regiones que SYS-01 recrea al arrancar.
 *   Dar un permiso que ya tiene no cambia nada.
 *
 * Si la región falla solo se avisa en la consola: la ciudadanía no se deshace por eso.
 * Se usa desde el hilo principal.
 */
public class CitizenRegionSync implements Listener {

    private final CityRegionAdapter regions;
    private final CitizenshipServiceImpl citizenship;
    private final Logger logger;

    public CitizenRegionSync(CityRegionAdapter regions, CitizenshipServiceImpl citizenship, Logger logger) {
        this.regions = regions;
        this.citizenship = citizenship;
        this.logger = logger;
    }

    /** Añade como miembros a todos los ciudadanos actuales. Devuelve cuántos no se pudieron añadir. */
    public int syncAll() {
        int failed = 0;
        for (UUID cityId : citizenship.getCitiesWithCitizens()) {
            for (UUID playerId : citizenship.getCitizens(cityId)) {
                if (!regions.addMember(cityId, playerId)) {
                    failed++;
                }
            }
        }
        if (failed > 0) {
            logger.warning(failed + " ciudadanos no se pudieron añadir a la región de su ciudad: "
                    + "no podrán construir en ella hasta el próximo arranque.");
        }
        return failed;
    }

    // MONITOR: solo reacciona a lo que ya pasó, sin cambiar nada del evento.
    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoined(CitizenJoined event) {
        if (!regions.addMember(event.getCityId(), event.getPlayerId())) {
            logger.warning("No se pudo añadir al jugador " + event.getPlayerId() + " a la región de la ciudad "
                    + event.getCityId() + ": no podrá construir en ella hasta el próximo arranque.");
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRemoved(CitizenRemoved event) {
        if (!regions.removeMember(event.getCityId(), event.getPlayerId())) {
            logger.warning("No se pudo quitar al jugador " + event.getPlayerId() + " de la región de la ciudad "
                    + event.getCityId() + ": revísalo en WorldGuard.");
        }
    }
}
