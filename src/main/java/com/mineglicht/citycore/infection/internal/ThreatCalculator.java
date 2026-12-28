package com.mineglicht.citycore.infection.internal;

import java.util.List;
import java.util.OptionalDouble;

/**
 * Puntuación de amenaza de una aparición: suma de tres partes por tramos. Sin Bukkit:
 * solo números, para poder probarla sin servidor.
 */
public final class ThreatCalculator {

    /** Las tres partes y el total. */
    public record Threat(int city, int jp, int group) {

        public int total() {
            return city + jp + group;
        }
    }

    private ThreatCalculator() {
    }

    /**
     * @param distanceToCity distancia a la ciudad más cercana; vacío si en el mundo no hay ciudades
     *                       (cuenta como lo más lejos posible)
     * @param jpEarned       JP ganados en total por el jugador más cercano
     * @param groupSize      jugadores juntos, contando al más cercano (1 o más)
     */
    public static Threat score(InfectionSettings settings, OptionalDouble distanceToCity, long jpEarned,
                               int groupSize) {
        int city = distanceToCity.isPresent()
                ? points(settings.cityDistance(), distanceToCity.getAsDouble())
                : settings.cityDistance().size();
        return new Threat(city, points(settings.jpEarned(), jpEarned), points(settings.groupSize(), groupSize));
    }

    /** Un punto por cada límite que el valor alcanza (los límites van de menor a mayor). */
    static int points(List<Double> thresholds, double value) {
        int points = 0;
        for (double threshold : thresholds) {
            if (value < threshold) {
                break;
            }
            points++;
        }
        return points;
    }
}
