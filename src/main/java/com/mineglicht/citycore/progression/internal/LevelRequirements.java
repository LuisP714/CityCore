package com.mineglicht.citycore.progression.internal;

import java.util.Optional;
import java.util.TreeMap;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

import org.bukkit.configuration.ConfigurationSection;

/**
 * Niveles de ciudad (cities.levels de config.yml): requisito de JP y nivel máximo
 * del Gólem de cada nivel; y días sin conectarse para dejar de contar como activo
 * (cities.inactive-after-days).
 *
 * Se leen en cada uso (así /cc reload los cambia): solo se consultan al usar
 * /cc level, nunca en cada tick, y la tabla es pequeña. validate() se llama al
 * arrancar para que un error se vea en la consola enseguida.
 *
 * Reglas de la tabla: el nivel 1 es obligatorio (el nivel inicial) y los niveles
 * van seguidos (1, 2, 3...); el más alto es el nivel máximo.
 */
public class LevelRequirements {

    /**
     * Requisito de JP para llegar a un nivel.
     *
     * @param minJp   JP ganados en total que debe tener cada ciudadano que cuenta
     * @param percent porcentaje de los ciudadanos activos que debe tenerlos (0 = sin requisito)
     */
    public record Requirement(long minJp, int percent) {

        /** true si este nivel no pide JP. */
        public boolean none() {
            return percent == 0;
        }

        /**
         * Ciudadanos que deben cumplir: el porcentaje de los activos redondeado hacia
         * arriba y, si el nivel pide JP, al menos 1 (con casi nadie activo, el
         * redondeo podría dar 0 y la ciudad subiría sin que nadie cumpliera nada).
         */
        public int requiredCitizens(int activeCitizens) {
            if (none()) {
                return 0;
            }
            long rounded = ((long) percent * activeCitizens + 99) / 100; // hacia arriba, sin decimales
            return (int) Math.max(1, rounded);
        }
    }

    /** Lo que define cada nivel: su requisito de JP y hasta qué nivel se puede mejorar el Gólem. */
    record Level(Requirement requirement, int maxGolemLevel) {
    }

    static final String LEVELS_KEY = "cities.levels";
    static final String INACTIVE_KEY = "cities.inactive-after-days";

    private final Supplier<ConfigurationSection> levels;
    private final IntSupplier inactiveAfterDays;

    /**
     * @param levels            la sección cities.levels, leída en cada uso
     * @param inactiveAfterDays cities.inactive-after-days, leída en cada uso
     */
    public LevelRequirements(Supplier<ConfigurationSection> levels, IntSupplier inactiveAfterDays) {
        this.levels = levels;
        this.inactiveAfterDays = inactiveAfterDays;
    }

    /** Comprueba toda la configuración; lanza IllegalStateException con la clave que falla. */
    public void validate() {
        table();
        inactiveAfterDays();
    }

    /** Nivel más alto definido. */
    public int maxLevel() {
        return table().lastKey();
    }

    /** Requisito para llegar al nivel, o vacío si ese nivel no existe. */
    public Optional<Requirement> forLevel(int level) {
        return Optional.ofNullable(table().get(level)).map(Level::requirement);
    }

    /**
     * Nivel máximo del Gólem para una ciudad de ese nivel (paso 7.2). Un nivel por
     * encima del máximo usa el del nivel máximo.
     */
    public int maxGolemLevel(int cityLevel) {
        TreeMap<Integer, Level> table = table();
        var entry = table.floorEntry(Math.max(1, cityLevel));
        return entry.getValue().maxGolemLevel();
    }

    /** Días sin conectarse a partir de los cuales un ciudadano no cuenta (1 o más). */
    public int inactiveAfterDays() {
        int days = inactiveAfterDays.getAsInt();
        if (days < 1) {
            throw new IllegalStateException("La clave '" + INACTIVE_KEY + "' de config.yml debe ser 1 o más.");
        }
        return days;
    }

    private TreeMap<Integer, Level> table() {
        ConfigurationSection section = levels.get();
        TreeMap<Integer, Level> result = new TreeMap<>();
        for (String key : section.getKeys(false)) {
            int level;
            try {
                level = Integer.parseInt(key);
            } catch (NumberFormatException e) {
                throw error("'" + key + "' no es un nivel (número)");
            }
            String path = key + ".jp-requirement";
            if (!section.isConfigurationSection(path)) {
                throw error("al nivel " + level + " le falta jp-requirement (min-jp y percent)");
            }
            long minJp = section.getLong(path + ".min-jp", -1);
            int percent = section.getInt(path + ".percent", -1);
            if (minJp < 0) {
                throw error("min-jp del nivel " + level + " debe ser 0 o más");
            }
            if (percent < 0 || percent > 100) {
                throw error("percent del nivel " + level + " debe estar entre 0 y 100");
            }
            int maxGolem = section.getInt(key + ".max-golem-level", -1);
            if (maxGolem < 1 || maxGolem > level) {
                throw error("max-golem-level del nivel " + level + " debe estar entre 1 y " + level
                        + " (el Gólem nunca supera el nivel de la ciudad)");
            }
            result.put(level, new Level(new Requirement(minJp, percent), maxGolem));
        }
        if (!result.containsKey(1)) {
            throw error("falta el nivel 1 (el nivel inicial)");
        }
        if (result.firstKey() != 1 || result.lastKey() != result.size()) {
            throw error("los niveles deben ir seguidos desde el 1 (1, 2, 3...)");
        }
        int previous = 0;
        for (var entry : result.entrySet()) {
            if (entry.getValue().maxGolemLevel() < previous) {
                throw error("max-golem-level no puede bajar al subir de nivel (nivel " + entry.getKey() + ")");
            }
            previous = entry.getValue().maxGolemLevel();
        }
        return result;
    }

    private static IllegalStateException error(String detail) {
        return new IllegalStateException("En " + LEVELS_KEY + " de config.yml, " + detail + ".");
    }
}
