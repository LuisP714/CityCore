package com.mineglicht.citycore.infection.internal;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Predicate;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;

/**
 * Valores de infection.yml, leídos y comprobados de una vez (al arrancar y en cada
 * /cc reload). Inmutables: el listener de apariciones usa siempre una copia completa.
 * Cualquier error lanza IllegalStateException con la clave que falla.
 *
 * @param worlds       mundos donde hay infección (por nombre)
 * @param mobs         tipos de mob que pueden infectarse
 * @param playerRadius bloques: sin jugador a esta distancia, el mob sale normal
 * @param cityDistance límites de distancia a la ciudad más cercana (cada uno superado = 1 punto)
 * @param jpEarned     límites de JP ganados en total por el jugador más cercano
 * @param groupRadius  bloques alrededor del jugador más cercano en los que se cuentan jugadores
 * @param groupSize    límites de jugadores juntos (contando al más cercano)
 * @param chances      puntuación mínima → probabilidades (%) de tier 1, 2 y 3; el resto, normal
 * @param tiers        tier (1 a 3) → vida extra y efectos
 * @param reinforcements refuerzos que llama un infectado en su primer combate (11.2)
 *
 * Las recompensas por matar infectados no van aquí: son de SYS-07 (rewards.yml).
 */
public record InfectionSettings(Set<String> worlds, Set<EntityType> mobs, double playerRadius,
                                List<Double> cityDistance, List<Double> jpEarned, double groupRadius,
                                List<Double> groupSize, NavigableMap<Integer, Chances> chances,
                                Map<Integer, Tier> tiers, Reinforcements reinforcements) {

    /** Probabilidades en % de cada tier (la suma, 100 como mucho). */
    public record Chances(double tier1, double tier2, double tier3) {
    }

    /**
     * @param healthBonus vida extra en % (25 = +25 %)
     * @param effects     efecto (nombre de Minecraft, por ejemplo "speed") → nivel (1 = I)
     */
    public record Tier(double healthBonus, Map<String, Integer> effects) {
    }

    /**
     * Refuerzos (sección reinforcements). Tiempos en ticks.
     *
     * @param calls             tier de quien llama (1 a 3) → probabilidad y cuántos
     * @param tier              tier de los refuerzos (0 = mobs normales)
     * @param maxPerRoll        tope de refuerzos por tirada
     * @param minDistance       bloques mínimos desde quien llama
     * @param maxDistance       bloques máximos desde quien llama
     * @param heightRange       bloques hacia arriba y abajo en los que se busca suelo
     * @param spawnAttempts     posiciones al azar que se prueban por refuerzo
     * @param nearbyRadius      bloques en los que se cuentan los infectados que ya hay
     * @param maxInfectedNearby con esta cantidad de infectados cerca no llegan más
     * @param playerCooldown    ticks sin refuerzos contra el mismo jugador tras llamarlos
     * @param lostTargetTime    ticks sin objetivo tras los que un refuerzo desaparece
     * @param checkEvery        ticks entre revisiones de los refuerzos vivos
     * @param sound             sonido al llegar (clave de Minecraft)
     */
    public record Reinforcements(Map<Integer, Call> calls, int tier, int maxPerRoll, double minDistance,
                                 double maxDistance, int heightRange, int spawnAttempts, double nearbyRadius,
                                 int maxInfectedNearby, long playerCooldown, long lostTargetTime, long checkEvery,
                                 String sound) {
    }

    /** Probabilidad (%) de llamar refuerzos y cuántos (entre min y max). */
    public record Call(double chance, int min, int max) {
    }

    /** Ticks del servidor por segundo. No es un valor de juego. */
    static final int TICKS_PER_SECOND = 20;

    public static final int MAX_TIER = 3;
    static final String FILE = "infection.yml";

    /**
     * Lee infection.yml entero.
     *
     * @param effectExists si existe un efecto con ese nombre (el registro de Minecraft; en las pruebas, uno falso)
     */
    public static InfectionSettings read(ConfigurationSection root, Predicate<String> effectExists) {
        Set<String> worlds = Set.copyOf(stringList(root, "worlds"));
        Set<EntityType> mobs = EnumSet.noneOf(EntityType.class);
        for (String name : stringList(root, "mobs")) {
            EntityType type;
            try {
                type = EntityType.valueOf(name.toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                type = null;
            }
            if (type == null || type.getEntityClass() == null
                    || !LivingEntity.class.isAssignableFrom(type.getEntityClass())) {
                throw error("mobs", "tiene '" + name + "', que no es una criatura");
            }
            mobs.add(type);
        }
        double playerRadius = positive(root, "player-radius");
        ConfigurationSection threat = section(root, "threat");
        List<Double> cityDistance = thresholds(threat, "threat.city-distance");
        List<Double> jpEarned = thresholds(threat, "threat.jp-earned");
        double groupRadius = positive(threat, "group-radius", "threat.group-radius");
        List<Double> groupSize = thresholds(threat, "threat.group-size");
        int maxScore = cityDistance.size() + jpEarned.size() + groupSize.size();
        return new InfectionSettings(worlds, Collections.unmodifiableSet(mobs), playerRadius, cityDistance, jpEarned,
                groupRadius, groupSize, readChances(section(root, "chances"), maxScore),
                readTiers(section(root, "tiers"), effectExists), readReinforcements(section(root, "reinforcements")));
    }

    /** Puntuación más alta posible (un punto por cada límite). */
    public int maxScore() {
        return cityDistance.size() + jpEarned.size() + groupSize.size();
    }

    private static NavigableMap<Integer, Chances> readChances(ConfigurationSection section, int maxScore) {
        NavigableMap<Integer, Chances> result = new TreeMap<>();
        for (String key : section.getKeys(false)) {
            int score;
            try {
                score = Integer.parseInt(key);
            } catch (NumberFormatException e) {
                throw error("chances", "tiene la clave '" + key + "', que debe ser una puntuación (0 o más)");
            }
            if (score < 0 || score > maxScore) {
                throw error("chances." + key, "debe ser una puntuación entre 0 y " + maxScore);
            }
            List<?> values = section.getList(key);
            if (values == null || values.size() != MAX_TIER || values.stream().anyMatch(v -> !(v instanceof Number))) {
                throw error("chances." + key, "debe ser una lista de " + MAX_TIER
                        + " porcentajes (tier 1, 2 y 3), por ejemplo [25, 5, 0]");
            }
            double t1 = ((Number) values.get(0)).doubleValue();
            double t2 = ((Number) values.get(1)).doubleValue();
            double t3 = ((Number) values.get(2)).doubleValue();
            if (t1 < 0 || t2 < 0 || t3 < 0 || t1 + t2 + t3 > 100) {
                throw error("chances." + key, "debe tener porcentajes de 0 o más que sumen 100 como mucho");
            }
            result.put(score, new Chances(t1, t2, t3));
        }
        if (!result.containsKey(0)) {
            throw error("chances", "debe empezar en la puntuación 0");
        }
        return Collections.unmodifiableNavigableMap(result);
    }

    private static Map<Integer, Tier> readTiers(ConfigurationSection section, Predicate<String> effectExists) {
        Map<Integer, Tier> result = new LinkedHashMap<>();
        for (int tier = 1; tier <= MAX_TIER; tier++) {
            String path = "tiers." + tier;
            ConfigurationSection tierSection = section.getConfigurationSection(String.valueOf(tier));
            if (tierSection == null) {
                throw new IllegalStateException("Falta la sección '" + path + "' en " + FILE + ".");
            }
            double bonus = number(tierSection, "health-bonus", path + ".health-bonus");
            if (bonus < 0) {
                throw error(path + ".health-bonus", "debe ser 0 o más (%)");
            }
            Map<String, Integer> effects = new LinkedHashMap<>();
            ConfigurationSection effectSection = tierSection.getConfigurationSection("effects");
            if (effectSection != null) {
                for (String name : effectSection.getKeys(false)) {
                    String effect = name.toLowerCase(Locale.ROOT);
                    if (!effectExists.test(effect)) {
                        throw error(path + ".effects", "tiene '" + name + "', que no es un efecto (por ejemplo speed)");
                    }
                    Object level = effectSection.get(name);
                    if (!(level instanceof Integer number) || number < 1) {
                        throw error(path + ".effects." + name, "debe ser un nivel entero de 1 o más");
                    }
                    effects.put(effect, number);
                }
            }
            result.put(tier, new Tier(bonus, Collections.unmodifiableMap(effects)));
        }
        return Collections.unmodifiableMap(result);
    }

    private static Reinforcements readReinforcements(ConfigurationSection section) {
        String base = "reinforcements";
        Map<Integer, Call> calls = new LinkedHashMap<>();
        ConfigurationSection callSection = section(section, "calls", base + ".calls");
        for (int tier = 1; tier <= MAX_TIER; tier++) {
            String path = base + ".calls." + tier;
            ConfigurationSection call = callSection.getConfigurationSection(String.valueOf(tier));
            if (call == null) {
                throw new IllegalStateException("Falta la sección '" + path + "' en " + FILE + ".");
            }
            double chance = number(call, "chance", path + ".chance");
            if (chance < 0 || chance > 100) {
                throw error(path + ".chance", "debe ser un porcentaje de 0 a 100");
            }
            int min = positiveInt(call, "min", path + ".min");
            int max = positiveInt(call, "max", path + ".max");
            if (max < min) {
                throw error(path + ".max", "debe ser igual o mayor que min");
            }
            calls.put(tier, new Call(chance, min, max));
        }
        Object tierValue = section.get("tier");
        if (!(tierValue instanceof Integer tier) || tier < 0 || tier > MAX_TIER) {
            throw error(base + ".tier", "debe ser un tier de 0 (normales) a " + MAX_TIER);
        }
        double minDistance = number(section, "min-distance", base + ".min-distance");
        double maxDistance = positive(section, "max-distance", base + ".max-distance");
        if (minDistance < 0 || maxDistance <= minDistance) {
            throw error(base + ".max-distance", "debe ser mayor que min-distance (y min-distance, 0 o más)");
        }
        Object height = section.get("height-range");
        if (!(height instanceof Integer heightRange) || heightRange < 0) {
            throw error(base + ".height-range", "debe ser un número entero de 0 o más");
        }
        String sound = section.getString("sound");
        if (sound == null || !sound.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) {
            throw error(base + ".sound", "debe ser un sonido como \"minecraft:entity.evoker.prepare_summon\"");
        }
        return new Reinforcements(Collections.unmodifiableMap(calls), tier,
                positiveInt(section, "max-per-roll", base + ".max-per-roll"), minDistance, maxDistance, heightRange,
                positiveInt(section, "spawn-attempts", base + ".spawn-attempts"),
                positive(section, "nearby-radius", base + ".nearby-radius"),
                positiveInt(section, "max-infected-nearby", base + ".max-infected-nearby"),
                ticks(section, "player-cooldown", base + ".player-cooldown", false),
                ticks(section, "lost-target-time", base + ".lost-target-time", true),
                ticks(section, "check-every", base + ".check-every", true), sound);
    }

    /** Segundos convertidos a ticks; positive = mayor que 0, si no, 0 o más. */
    private static long ticks(ConfigurationSection section, String key, String path, boolean positive) {
        double seconds = number(section, key, path);
        long ticks = Math.round(seconds * TICKS_PER_SECOND);
        if (seconds < 0 || (positive && ticks < 1)) {
            throw error(path, positive ? "debe ser mayor que 0 (segundos)" : "debe ser 0 o más (segundos)");
        }
        return ticks;
    }

    private static int positiveInt(ConfigurationSection section, String key, String path) {
        Object value = section.get(key);
        if (!(value instanceof Integer number) || number < 1) {
            throw error(path, value == null ? "falta" : "debe ser un número entero de 1 o más");
        }
        return number;
    }

    /** Lista de límites crecientes, de 0 o más. */
    private static List<Double> thresholds(ConfigurationSection section, String path) {
        String key = path.substring(path.lastIndexOf('.') + 1);
        List<?> values = section.getList(key);
        if (values == null || values.isEmpty()) {
            throw error(path, "debe ser una lista de límites, por ejemplo [300, 1500, 4000]");
        }
        List<Double> result = new ArrayList<>();
        double previous = -1;
        for (Object value : values) {
            if (!(value instanceof Number number) || number.doubleValue() < 0 || number.doubleValue() <= previous) {
                throw error(path, "debe tener números de 0 o más, de menor a mayor");
            }
            previous = number.doubleValue();
            result.add(previous);
        }
        return List.copyOf(result);
    }

    private static List<String> stringList(ConfigurationSection section, String key) {
        List<?> values = section.getList(key);
        if (values == null || values.isEmpty() || values.stream().anyMatch(v -> !(v instanceof String))) {
            throw error(key, "debe ser una lista de nombres");
        }
        return values.stream().map(String.class::cast).toList();
    }

    private static ConfigurationSection section(ConfigurationSection parent, String key) {
        ConfigurationSection section = parent.getConfigurationSection(key);
        if (section == null) {
            throw new IllegalStateException("Falta la sección '" + key + "' en " + FILE + ".");
        }
        return section;
    }

    private static ConfigurationSection section(ConfigurationSection parent, String key, String path) {
        ConfigurationSection section = parent.getConfigurationSection(key);
        if (section == null) {
            throw new IllegalStateException("Falta la sección '" + path + "' en " + FILE + ".");
        }
        return section;
    }

    private static double positive(ConfigurationSection section, String key) {
        return positive(section, key, key);
    }

    private static double positive(ConfigurationSection section, String key, String path) {
        double value = number(section, key, path);
        if (value <= 0) {
            throw error(path, "debe ser mayor que 0");
        }
        return value;
    }

    private static double number(ConfigurationSection section, String key, String path) {
        Object value = section.get(key);
        if (!(value instanceof Number number)) {
            throw error(path, value == null ? "falta" : "debe ser un número");
        }
        return number.doubleValue();
    }

    private static IllegalStateException error(String path, String detail) {
        return new IllegalStateException("La clave '" + path + "' de " + FILE + " " + detail + ".");
    }
}
