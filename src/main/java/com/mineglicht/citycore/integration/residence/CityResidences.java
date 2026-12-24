package com.mineglicht.citycore.integration.residence;

import java.util.Optional;
import java.util.UUID;

import com.mineglicht.citycore.integration.region.RegionBounds;

/**
 * Las regiones de Residence de los jugadores dentro de las ciudades (casas, tiendas, subzonas).
 * Las crean los jugadores con los comandos de Residence; CityCore solo:
 * - impide que se creen fuera de una ciudad o en una ciudad que no es la del jugador
 *   (ResidenceClaimListener);
 * - las abre durante el saqueo de un asedio y después les devuelve sus flags (SYS-04);
 * - avisa si un territorio nuevo de ciudad cortaría una de ellas (SYS-01).
 *
 * Todo en el hilo principal. Si Residence no está instalado se usa NONE, que no hace nada.
 */
public interface CityResidences {

    /**
     * Nombre de una región de Residence que este territorio dejaría a medias (una parte dentro
     * y otra fuera), o vacío si no corta ninguna. Las que quedan enteras dentro o fuera no cuentan.
     */
    Optional<String> findCut(RegionBounds territory);

    /**
     * Abre para todos los flags de residence.protection-flags en todas las regiones de Residence
     * de la ciudad (y sus subzonas), guardando antes cómo estaban. Si ya estaban abiertas, no hace nada.
     */
    boolean open(UUID cityId);

    /** Devuelve a las regiones abiertas de la ciudad sus flags originales. Sin nada abierto, no hace nada. */
    boolean restore(UUID cityId);

    /** Sin Residence instalado: no hay regiones de jugadores que abrir ni que cortar. */
    CityResidences NONE = new CityResidences() {
        @Override
        public Optional<String> findCut(RegionBounds territory) {
            return Optional.empty();
        }

        @Override
        public boolean open(UUID cityId) {
            return true;
        }

        @Override
        public boolean restore(UUID cityId) {
            return true;
        }
    };
}
