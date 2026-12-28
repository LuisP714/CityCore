package com.mineglicht.citycore.cities.territory.api;

import java.util.Optional;
import java.util.OptionalDouble;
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

    /**
     * Distancia en horizontal desde (x, z) hasta el borde del territorio más cercano de ese
     * mundo (0 si está dentro), o vacío si en ese mundo no hay ciudades. Recorre los
     * territorios uno a uno, como getCityAt. Implementado por SYS-01; es default solo para
     * no romper otras implementaciones.
     */
    default OptionalDouble distanceToNearestCity(String world, double x, double z) {
        throw new UnsupportedOperationException("distanceToNearestCity no está implementado.");
    }
}
