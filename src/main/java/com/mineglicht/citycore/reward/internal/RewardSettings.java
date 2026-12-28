package com.mineglicht.citycore.reward.internal;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;

import org.bukkit.configuration.ConfigurationSection;

/**
 * Valores de rewards.yml (SYS-07 Recompensas), leídos y comprobados de una vez (al arrancar
 * y en cada /cc reload). Inmutables. Cualquier error lanza IllegalStateException con la
 * clave que falla. Por ahora solo hay una sección: infection (matar infectados).
 *
 * @param infection recompensas por matar infectados y refuerzos
 */
public record RewardSettings(Infection infection) {

    /**
     * Sección infection.
     *
     * @param jp              tier (1 a 3) → JP (entre min y max)
     * @param reinforcementJp JP por matar un refuerzo
     * @param drops           tier (1 a 3) → drops extra (los refuerzos no sueltan)
     * @param skippedCustom   líneas de ítems personalizados que se saltan hasta que existan (paso 8.1)
     */
    public record Infection(Map<Integer, Range> jp, Range reinforcementJp, Map<Integer, List<Drop>> drops,
                            int skippedCustom) {
    }

    /** Cantidad entre min y max (los dos incluidos). */
    public record Range(int min, int max) {

        /** Un número al azar entre min y max. */
        public int roll() {
            return min + ThreadLocalRandom.current().nextInt(max - min + 1);
        }
    }

    /**
     * Un drop extra: ítem de Minecraft (nombre en minúsculas, por ejemplo "diamond"),
     * probabilidad (%) y cantidad.
     */
    public record Drop(String item, double chance, int min, int max) {
    }

    /** Tiers de infección (los mismos que infection.yml). */
    static final int INFECTION_TIERS = 3;
    /** Prefijo de los ítems personalizados de items.yml (paso 8.1, de Mardaks). */
    static final String CUSTOM_PREFIX = "custom:";
    static final String FILE = "rewards.yml";

    /**
     * Lee rewards.yml entero.
     *
     * @param itemExists si existe un ítem de Minecraft con ese nombre (en las pruebas, uno falso)
     */
    public static RewardSettings read(ConfigurationSection root, Predicate<String> itemExists) {
        return new RewardSettings(readInfection(section(root, "infection", "infection"), itemExists));
    }

    private static Infection readInfection(ConfigurationSection section, Predicate<String> itemExists) {
        String base = "infection";
        ConfigurationSection jpSection = section(section, "jp", base + ".jp");
        Map<Integer, Range> jp = new LinkedHashMap<>();
        for (int tier = 1; tier <= INFECTION_TIERS; tier++) {
            jp.put(tier, range(jpSection, String.valueOf(tier), base + ".jp." + tier));
        }
        Range reinforcementJp = range(jpSection, "reinforcement", base + ".jp.reinforcement");

        ConfigurationSection dropSection = section(section, "drops", base + ".drops");
        Map<Integer, List<Drop>> drops = new LinkedHashMap<>();
        int skipped = 0;
        for (int tier = 1; tier <= INFECTION_TIERS; tier++) {
            String path = base + ".drops." + tier;
            List<Drop> list = new ArrayList<>();
            List<Map<?, ?>> lines = dropSection.getMapList(String.valueOf(tier));
            for (int i = 0; i < lines.size(); i++) {
                String linePath = path + "[" + (i + 1) + "]";
                Map<?, ?> line = lines.get(i);
                Object item = line.get("item");
                if (!(item instanceof String name) || name.isBlank()) {
                    throw error(linePath + ".item", "debe ser un ítem, por ejemplo DIAMOND o custom:<id>");
                }
                double chance = mapNumber(line, "chance", linePath);
                if (chance < 0 || chance > 100) {
                    throw error(linePath + ".chance", "debe ser un porcentaje de 0 a 100");
                }
                int min = mapPositiveInt(line, "min", linePath);
                int max = mapPositiveInt(line, "max", linePath);
                if (max < min) {
                    throw error(linePath + ".max", "debe ser igual o mayor que min");
                }
                String itemName = name.toLowerCase(Locale.ROOT);
                if (itemName.startsWith(CUSTOM_PREFIX)) {
                    skipped++; // ítems personalizados: aún no existen (paso 8.1)
                    continue;
                }
                if (!itemExists.test(itemName)) {
                    throw error(linePath + ".item", "tiene '" + name + "', que no es un ítem de Minecraft");
                }
                list.add(new Drop(itemName, chance, min, max));
            }
            drops.put(tier, List.copyOf(list));
        }
        return new Infection(Collections.unmodifiableMap(jp), reinforcementJp, Collections.unmodifiableMap(drops),
                skipped);
    }

    /** {min, max}: enteros de 0 o más, max igual o mayor que min. */
    private static Range range(ConfigurationSection parent, String key, String path) {
        ConfigurationSection section = section(parent, key, path);
        Object min = section.get("min");
        Object max = section.get("max");
        if (!(min instanceof Integer low) || low < 0) {
            throw error(path + ".min", "debe ser un número entero de 0 o más");
        }
        if (!(max instanceof Integer high) || high < low) {
            throw error(path + ".max", "debe ser un número entero igual o mayor que min");
        }
        return new Range(low, high);
    }

    private static double mapNumber(Map<?, ?> line, String key, String path) {
        Object value = line.get(key);
        if (!(value instanceof Number number)) {
            throw error(path + "." + key, value == null ? "falta" : "debe ser un número");
        }
        return number.doubleValue();
    }

    private static int mapPositiveInt(Map<?, ?> line, String key, String path) {
        Object value = line.get(key);
        if (!(value instanceof Integer number) || number < 1) {
            throw error(path + "." + key, value == null ? "falta" : "debe ser un número entero de 1 o más");
        }
        return number;
    }

    private static ConfigurationSection section(ConfigurationSection parent, String key, String path) {
        ConfigurationSection section = parent.getConfigurationSection(key);
        if (section == null) {
            throw new IllegalStateException("Falta la sección '" + path + "' en " + FILE + ".");
        }
        return section;
    }

    private static IllegalStateException error(String path, String detail) {
        return new IllegalStateException("La clave '" + path + "' de " + FILE + " " + detail + ".");
    }
}
