package com.mineglicht.citycore.cities.territory.api;

import java.util.Optional;
import java.util.UUID;

/**
 * Territorios de las ciudades (parte de SYS-01). Se obtiene del ServiceRegistry.
 * Se usa desde el hilo principal.
 */
public interface TerritoryService {

    Optional<Territory> getTerritory(UUID cityId);

    /**
     * Ciudad cuyo territorio contiene el bloque (x, z) de ese mundo.
     * Recorre los territorios uno a uno: con pocas ciudades son unas pocas comparaciones.
     */
    Optional<UUID> getCityAt(String world, int x, int z);
}
