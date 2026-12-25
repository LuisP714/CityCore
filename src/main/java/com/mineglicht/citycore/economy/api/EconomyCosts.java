package com.mineglicht.citycore.economy.api;

import java.util.OptionalLong;

/**
 * Precios en GLICHTCOINS que fija la economía (SYS-05), leídos de economy.yml.
 * Los demás módulos los piden aquí en lugar de leer el archivo: así cada
 * sistema administra sus propios datos. Se obtiene del ServiceRegistry.
 *
 * Los valores están ya comprobados al cargar el archivo: estos métodos no
 * fallan por un economy.yml mal escrito (un error al recargar deja los anteriores).
 */
public interface EconomyCosts {

    /**
     * Precio por cada bloque de superficie nueva al expandir una ciudad de ese
     * nivel (0 o más; puede tener decimales). Si el nivel no está en la tabla,
     * se usa el más alto definido por debajo.
     */
    double expansionPricePerBlock(int cityLevel);

    /** Coste de subir una ciudad a targetLevel, o vacío si ese nivel no existe (no se puede subir). */
    OptionalLong cityLevelCost(int targetLevel);

    /** Coste de mejorar el Gólem de una ciudad a targetLevel, o vacío si ese nivel no existe. */
    OptionalLong golemLevelCost(int targetLevel);
}
