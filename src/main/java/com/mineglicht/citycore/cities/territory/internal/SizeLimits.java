package com.mineglicht.citycore.cities.territory.internal;

import java.util.function.Supplier;

import org.bukkit.configuration.ConfigurationSection;

/**
 * Tamaño máximo del territorio según el nivel (territory.max-size-per-level).
 *
 * Si un nivel no aparece en la tabla, se usa el del nivel más alto definido por
 * debajo (así añadir niveles nuevos en SYS-06 no rompe nada si aún no tienen fila).
 */
public class SizeLimits {

    /** Ancho (X) y largo (Z) máximos, en bloques. */
    public record Size(int width, int length) {
    }

    static final String KEY = "territory.max-size-per-level";

    private final Supplier<ConfigurationSection> table;

    /** @param table la sección territory.max-size-per-level, leída en cada uso (sirve /cc reload) */
    public SizeLimits(Supplier<ConfigurationSection> table) {
        this.table = table;
    }

    public Size maxFor(int level) {
        ConfigurationSection section = table.get();
        int best = Integer.MIN_VALUE;
        for (String key : section.getKeys(false)) {
            int defined;
            try {
                defined = Integer.parseInt(key);
            } catch (NumberFormatException e) {
                throw new IllegalStateException("En " + KEY + " de config.yml, '" + key + "' no es un nivel (número).");
            }
            if (defined <= level && defined > best) {
                best = defined;
            }
        }
        if (best == Integer.MIN_VALUE) {
            throw new IllegalStateException("Falta el tamaño del nivel " + level + " (o uno menor) en " + KEY
                    + " de config.yml.");
        }
        String path = String.valueOf(best);
        int width = section.getInt(path + ".width", -1);
        int length = section.getInt(path + ".length", -1);
        if (width < 1 || length < 1) {
            throw new IllegalStateException("El nivel " + best + " de " + KEY
                    + " de config.yml necesita width y length de al menos 1.");
        }
        return new Size(width, length);
    }
}
