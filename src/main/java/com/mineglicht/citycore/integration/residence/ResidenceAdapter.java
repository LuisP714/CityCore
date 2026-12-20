package com.mineglicht.citycore.integration.residence;

import java.util.UUID;

/**
 * Nuestra interfaz para hablar con Residence. Ningún módulo usa la API de
 * Residence directamente: si Residence cambia, solo cambia la implementación.
 *
 * Cada ciudad tiene una sola región, idéntica a su territorio.
 * Todos los métodos se llaman en el hilo principal (Residence usa la API de Bukkit).
 * Devuelven true si la operación se hizo; false si falló (por ejemplo, para que
 * una expansión pueda revertirse).
 */
public interface ResidenceAdapter {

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
}
