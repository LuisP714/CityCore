package com.mineglicht.citycore.economy.internal;

import java.util.Map;
import java.util.NavigableMap;
import java.util.OptionalLong;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.function.Supplier;

import org.bukkit.configuration.ConfigurationSection;

import com.mineglicht.citycore.economy.api.EconomyCosts;

/**
 * EconomyCosts leído de la sección "costs" de economy.yml.
 *
 * La sección se lee y se comprueba entera una sola vez (al arrancar y en cada
 * /cc reload) y se guarda en tablas inmutables: cada consulta es buscar en un
 * mapa, sin volver a leer el YAML. Si el archivo nuevo tiene un error, refresh
 * lanza la excepción y se siguen usando las tablas anteriores.
 */
public class ConfigEconomyCosts implements EconomyCosts {

    static final String SECTION = "costs";
    static final String PRICE_PER_BLOCK = "expansion-price-per-block";
    static final String CITY_LEVEL = "city-level";
    static final String GOLEM_LEVEL = "golem-level";

    private static final String PRICE_RULE = "un número de 0 o más";
    private static final String AMOUNT_RULE = "un número entero de 0 o más";

    /** Las tres tablas, por nivel. */
    private record Tables(NavigableMap<Integer, Double> pricePerBlock,
                          Map<Integer, Long> cityLevel,
                          Map<Integer, Long> golemLevel) {
    }

    private final Supplier<ConfigurationSection> costs;
    // volatile: se cambia entera de una vez al recargar.
    private volatile Tables tables;

    /** @param costs la sección "costs" de economy.yml, leída de nuevo en cada refresh */
    public ConfigEconomyCosts(Supplier<ConfigurationSection> costs) {
        this.costs = costs;
    }

    /** Lee y comprueba la sección. Llamar al arrancar y después de recargar economy.yml. */
    public void refresh() {
        ConfigurationSection section = costs.get();
        NavigableMap<Integer, Double> price = levels(section, PRICE_PER_BLOCK, ConfigEconomyCosts::price, PRICE_RULE);
        if (price.isEmpty() || price.firstKey() != 1) {
            throw new IllegalStateException("En " + path(PRICE_PER_BLOCK) + " de economy.yml falta el nivel 1.");
        }
        tables = new Tables(price,
                Map.copyOf(levels(section, CITY_LEVEL, ConfigEconomyCosts::amount, AMOUNT_RULE)),
                Map.copyOf(levels(section, GOLEM_LEVEL, ConfigEconomyCosts::amount, AMOUNT_RULE)));
    }

    @Override
    public double expansionPricePerBlock(int cityLevel) {
        Map.Entry<Integer, Double> entry = tables().pricePerBlock().floorEntry(cityLevel);
        // Nunca vacío para un nivel 1 o más: refresh exige el nivel 1.
        return entry == null ? tables().pricePerBlock().firstEntry().getValue() : entry.getValue();
    }

    @Override
    public OptionalLong cityLevelCost(int targetLevel) {
        Long cost = tables().cityLevel().get(targetLevel);
        return cost == null ? OptionalLong.empty() : OptionalLong.of(cost);
    }

    @Override
    public OptionalLong golemLevelCost(int targetLevel) {
        Long cost = tables().golemLevel().get(targetLevel);
        return cost == null ? OptionalLong.empty() : OptionalLong.of(cost);
    }

    private Tables tables() {
        Tables current = tables;
        if (current == null) {
            throw new IllegalStateException("Los costes de economy.yml aún no se han cargado (falta refresh()).");
        }
        return current;
    }

    // ---------- Lectura y comprobación ----------

    /**
     * Lee una tabla "nivel: valor". Cada valor lo convierte (y comprueba) parse,
     * que devuelve null si no es válido; rule describe el valor válido para el error.
     */
    private static <T> NavigableMap<Integer, T> levels(ConfigurationSection section, String key,
                                                       Function<Object, T> parse, String rule) {
        ConfigurationSection table = section.getConfigurationSection(key);
        if (table == null) {
            throw new IllegalStateException("Falta la tabla " + path(key) + " en economy.yml (nivel: valor).");
        }
        NavigableMap<Integer, T> result = new TreeMap<>();
        for (String level : table.getKeys(false)) {
            int number;
            try {
                number = Integer.parseInt(level);
            } catch (NumberFormatException e) {
                number = 0;
            }
            if (number < 1) {
                throw new IllegalStateException("En " + path(key) + " de economy.yml, '" + level
                        + "' no es un nivel (número de 1 o más).");
            }
            T value = parse.apply(table.get(level));
            if (value == null) {
                throw new IllegalStateException("En " + path(key) + " de economy.yml, el nivel " + level
                        + " debe ser " + rule + ".");
            }
            result.put(number, value);
        }
        return result;
    }

    /** Precio por bloque: número de 0 o más (admite decimales). */
    private static Double price(Object value) {
        if (!(value instanceof Number number)) {
            return null;
        }
        double price = number.doubleValue();
        return price >= 0 && !Double.isInfinite(price) ? price : null; // >= 0 también rechaza NaN
    }

    /** Cantidad de GLICHTCOINS: entero de 0 o más (la economía usa enteros). */
    private static Long amount(Object value) {
        if (value instanceof Integer || value instanceof Long) {
            long amount = ((Number) value).longValue();
            return amount >= 0 ? amount : null;
        }
        return null;
    }

    private static String path(String key) {
        return SECTION + "." + key;
    }
}
