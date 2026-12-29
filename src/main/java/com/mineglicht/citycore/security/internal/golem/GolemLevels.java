package com.mineglicht.citycore.security.internal.golem;

import java.util.TreeMap;
import java.util.function.Supplier;

import org.bukkit.configuration.ConfigurationSection;

/**
 * Valores de cada nivel del Gólem (security.golems.levels de config.yml, paso 9.1):
 * vida del principal, cuántos secundarios hay y su vida.
 *
 * Se leen en cada uso (así /cc reload los cambia): solo se consultan al crear un
 * Gólem, al cargar su chunk o al cambiar de nivel, nunca en cada tick.
 * validate() se llama al arrancar para que un error se vea enseguida.
 *
 * Reglas de la tabla (las mismas que cities.levels): el nivel 1 es obligatorio
 * y los niveles van seguidos (1, 2, 3...); el más alto es el nivel máximo.
 */
public class GolemLevels {

    /**
     * Lo que da un nivel.
     *
     * @param mainHealth      vida máxima del principal (en medios corazones)
     * @param secondaryCount  Gólems secundarios (0 o más)
     * @param secondaryHealth vida máxima de cada secundario
     */
    public record Stats(double mainHealth, int secondaryCount, double secondaryHealth) {

        /** Vida máxima del Gólem con ese número (0 = principal). */
        public double health(int slot) {
            return slot == GolemFactory.MAIN_SLOT ? mainHealth : secondaryHealth;
        }
    }

    static final String KEY = "security.golems.levels";

    private final Supplier<ConfigurationSection> section;

    /** @param section la sección security.golems.levels, leída en cada uso */
    public GolemLevels(Supplier<ConfigurationSection> section) {
        this.section = section;
    }

    /** Comprueba toda la tabla; lanza IllegalStateException con la clave que falla. */
    public void validate() {
        table();
    }

    /** Nivel más alto definido. */
    public int maxLevel() {
        return table().lastKey();
    }

    /**
     * Valores de un nivel. Un nivel por encima del máximo (por ejemplo, si se
     * quitó un nivel de config.yml) usa el del nivel máximo.
     */
    public Stats stats(int level) {
        return table().floorEntry(Math.max(1, level)).getValue();
    }

    private TreeMap<Integer, Stats> table() {
        ConfigurationSection levels = section.get();
        TreeMap<Integer, Stats> result = new TreeMap<>();
        for (String key : levels.getKeys(false)) {
            int level;
            try {
                level = Integer.parseInt(key);
            } catch (NumberFormatException e) {
                throw error("'" + key + "' no es un nivel (número)");
            }
            double mainHealth = levels.getDouble(key + ".main-health", -1);
            int secondaryCount = levels.getInt(key + ".secondary-count", -1);
            double secondaryHealth = levels.getDouble(key + ".secondary-health", -1);
            if (mainHealth <= 0) {
                throw error("main-health del nivel " + level + " debe ser mayor que 0");
            }
            if (secondaryCount < 0) {
                throw error("secondary-count del nivel " + level + " debe ser 0 o más");
            }
            if (secondaryHealth <= 0) {
                throw error("secondary-health del nivel " + level + " debe ser mayor que 0");
            }
            result.put(level, new Stats(mainHealth, secondaryCount, secondaryHealth));
        }
        if (!result.containsKey(1)) {
            throw error("falta el nivel 1 (el nivel inicial)");
        }
        if (result.firstKey() != 1 || result.lastKey() != result.size()) {
            throw error("los niveles deben ir seguidos desde el 1 (1, 2, 3...)");
        }
        return result;
    }

    private static IllegalStateException error(String detail) {
        return new IllegalStateException("En " + KEY + " de config.yml, " + detail + ".");
    }
}
