package com.mineglicht.citycore.integration.residence;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * PROVISIONAL: adaptador mientras Residence no está integrado (falta su .jar).
 *
 * No crea nada en el mundo: recuerda las regiones en memoria y anota cada
 * operación en la consola, para poder probar ciudades, territorio y expansión.
 * Los territorios NO protegen nada mientras se use este adaptador.
 * Se sustituirá por ResidenceAdapterImpl.
 */
public class PendingResidenceAdapter implements ResidenceAdapter {

    private final Logger logger;
    private final Map<UUID, RegionBounds> regions = new HashMap<>();
    /** Ciudad → jugadores con permisos de miembro en su región. */
    private final Map<UUID, Set<UUID>> members = new HashMap<>();

    public PendingResidenceAdapter(Logger logger) {
        this.logger = logger;
    }

    @Override
    public boolean createRegion(UUID cityId, RegionBounds bounds) {
        if (regions.putIfAbsent(cityId, bounds) != null) {
            logger.warning("[Residence (provisional)] La ciudad " + cityId + " ya tiene región.");
            return false;
        }
        log("Región creada para " + cityId + ": " + describe(bounds));
        return true;
    }

    @Override
    public boolean resizeRegion(UUID cityId, RegionBounds bounds) {
        if (regions.replace(cityId, bounds) == null) {
            logger.warning("[Residence (provisional)] La ciudad " + cityId + " no tiene región que cambiar.");
            return false;
        }
        log("Región de " + cityId + " cambiada a " + describe(bounds));
        return true;
    }

    @Override
    public boolean deleteRegion(UUID cityId) {
        // Borrar algo que no existe cuenta como hecho: el resultado es el mismo (no hay región).
        regions.remove(cityId);
        members.remove(cityId); // los miembros se van con la región, como en Residence
        log("Región de " + cityId + " borrada.");
        return true;
    }

    @Override
    public boolean setProtection(UUID cityId, boolean enabled) {
        if (!regions.containsKey(cityId)) {
            return false;
        }
        log("Protección de " + cityId + (enabled ? " activada." : " desactivada."));
        return true;
    }

    @Override
    public boolean hasRegion(UUID cityId) {
        return regions.containsKey(cityId);
    }

    @Override
    public boolean addMember(UUID cityId, UUID playerId) {
        if (!regions.containsKey(cityId)) {
            logger.warning("[Residence (provisional)] La ciudad " + cityId + " no tiene región: no se añadió a "
                    + playerId + ".");
            return false;
        }
        members.computeIfAbsent(cityId, id -> new HashSet<>()).add(playerId);
        log("Miembro " + playerId + " añadido a la región de " + cityId + ".");
        return true;
    }

    @Override
    public boolean removeMember(UUID cityId, UUID playerId) {
        // Sin región (o sin ese miembro) cuenta como hecho: el resultado es el mismo.
        Set<UUID> cityMembers = members.get(cityId);
        if (cityMembers != null && cityMembers.remove(playerId)) {
            log("Miembro " + playerId + " quitado de la región de " + cityId + ".");
        }
        return true;
    }

    /** true si el jugador es miembro de la región de la ciudad (para las pruebas). */
    boolean isMember(UUID cityId, UUID playerId) {
        Set<UUID> cityMembers = members.get(cityId);
        return cityMembers != null && cityMembers.contains(playerId);
    }

    private void log(String message) {
        logger.info("[Residence (provisional)] " + message);
    }

    private static String describe(RegionBounds b) {
        return b.world() + " x " + b.minX() + ".." + b.maxX() + ", z " + b.minZ() + ".." + b.maxZ();
    }
}
