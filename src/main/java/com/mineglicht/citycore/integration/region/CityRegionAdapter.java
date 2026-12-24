package com.mineglicht.citycore.integration.region;

import java.util.UUID;

/**
 * Nuestra interfaz para la región que protege el territorio de cada ciudad.
 * Ningún módulo usa la API del plugin de regiones (WorldGuard) directamente:
 * si cambia, solo cambia la implementación.
 *
 * Cada ciudad tiene una sola región, idéntica a su territorio. Las regiones de
 * Residence son otra cosa: las crean los jugadores dentro de las ciudades.
 * Todos los métodos se llaman en el hilo principal (usan la API de Bukkit).
 * Devuelven true si la operación se hizo; false si falló (por ejemplo, para que
 * una expansión pueda revertirse).
 */
public interface CityRegionAdapter {

    /** Crea la región de la ciudad. */
    boolean createRegion(UUID cityId, RegionBounds bounds);

    /** Cambia los límites de la región de la ciudad (expansión o reversión). */
    boolean resizeRegion(UUID cityId, RegionBounds bounds);

    /** Borra la región de la ciudad y sus protecciones. */
    boolean deleteRegion(UUID cityId);

    /** Activa o desactiva la protección de la región (p. ej. durante un asedio). */
    boolean setProtection(UUID cityId, boolean enabled);

    /** true si la ciudad tiene región (para verificar la eliminación). */
    boolean hasRegion(UUID cityId);

    /**
     * Hace al jugador miembro de la región de la ciudad, para que pueda construir en ella.
     * Lo usa SYS-02 al entrar en una ciudad.
     * Por defecto no hace nada (devuelve false): las implementaciones lo sobrescriben.
     */
    default boolean addMember(UUID cityId, UUID playerId) {
        return false;
    }

    /**
     * Quita al jugador de los miembros de la región de la ciudad. Si la región ya no existe
     * cuenta como hecho (devuelve true), igual que deleteRegion. Lo usa SYS-02 al salir.
     * Por defecto no hace nada (devuelve false): las implementaciones lo sobrescriben.
     */
    default boolean removeMember(UUID cityId, UUID playerId) {
        return false;
    }
}
