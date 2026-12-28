package com.mineglicht.citycore.jp.internal;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.DoubleSupplier;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import java.util.logging.Logger;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason;

import com.mineglicht.citycore.jp.api.JpEarningService;
import com.mineglicht.citycore.jp.api.JpService;

/**
 * Obtención de JP por actividad (paso 3.4), con los valores de jp.earning en config.yml.
 *
 * Cada vez que un jugador hace una actividad que puede dar JP se tira un dado:
 *   probabilidad final = chance de la actividad × multiplicador del tramo de su saldo
 * (tramos: con poco saldo se sube más rápido; sin tope fijo de JP).
 * Si gana, no puede volver a ganar de esa misma actividad durante "cooldown" segundos
 * (antiexploit: repetir una acción muy rápido no multiplica los JP).
 *
 * Igual que RequirementService, los valores se leen una vez y se vuelven a leer solo
 * si cambia la sección (tras /cc reload); si la nueva tiene un error, se sigue con la anterior.
 * Se usa desde el hilo principal.
 */
public class JpEarningEngine implements JpEarningService {

    /** Actividades que dan JP, con su clave en config.yml y en messages.yml. */
    public enum Activity {
        MINING("mining"),
        HARVEST("harvest"),
        MOB_KILL("mob-kill"),
        DISTANCE("distance");

        private final String key;

        Activity(String key) {
            this.key = key;
        }

        public String key() {
            return key;
        }
    }

    /** Probabilidad (0 a 1) de ganar y JP que se ganan. */
    public record Reward(double chance, long amount) {
    }

    /** Distancia: cada cuántos bloques se tira el dado y tope de bloques por segundo. */
    public record DistanceRule(long everyBlocks, long maxPerSecond, Reward reward) {
    }

    /** Desde qué saldo se aplica un multiplicador de probabilidad. */
    record Tier(long from, double multiplier) {
    }

    /** Todo jp.earning, ya comprobado. */
    record Settings(List<Tier> tiers, Map<Activity, Integer> cooldowns, Map<String, Reward> mining,
                    Set<String> crops, Reward harvest, Set<SpawnReason> excludedSpawns, Reward mobKill,
                    DistanceRule distance) {
    }

    private final JpService jp;
    private final Supplier<ConfigurationSection> section;
    private final Function<String, Optional<String>> blockName;
    private final DoubleSupplier random;
    private final LongSupplier nanoTime;
    private final Logger logger;

    private ConfigurationSection lastSection;
    private Settings settings;
    /** Último momento (nanoTime) en que cada jugador ganó JP de cada actividad. */
    private final Map<UUID, EnumMap<Activity, Long>> lastEarned = new HashMap<>();

    /**
     * @param section   la sección jp.earning de config.yml (se pide en cada uso)
     * @param blockName nombre de bloque válido en forma canónica, o vacío si no existe
     * @param random    número al azar entre 0 (incluido) y 1 (excluido); en las pruebas, uno fijo
     * @param nanoTime  reloj (System::nanoTime; en las pruebas, uno falso)
     */
    public JpEarningEngine(JpService jp, Supplier<ConfigurationSection> section,
                           Function<String, Optional<String>> blockName, DoubleSupplier random,
                           LongSupplier nanoTime, Logger logger) {
        this.jp = jp;
        this.section = section;
        this.blockName = blockName;
        this.random = random;
        this.nanoTime = nanoTime;
        this.logger = logger;
    }

    /** Lee jp.earning ya (al arrancar): si config.yml tiene un error, lanza IllegalStateException. */
    public void validate() {
        ConfigurationSection current = section.get();
        settings = parse(current);
        lastSection = current;
    }

    /** Recompensa por extraer el bloque (por nombre de Material), o vacío si no da JP. */
    public Optional<Reward> miningReward(String material) {
        return Optional.ofNullable(current().mining().get(material));
    }

    /** Recompensa por cosechar el cultivo (ya maduro), o vacío si no da JP. */
    public Optional<Reward> harvestReward(String material) {
        Settings s = current();
        return s.crops().contains(material) ? Optional.of(s.harvest()) : Optional.empty();
    }

    /** Recompensa por matar un mob hostil que apareció así, o vacío si su origen está excluido (spawner...). */
    public Optional<Reward> mobKillReward(SpawnReason spawnReason) {
        Settings s = current();
        return s.excludedSpawns().contains(spawnReason) ? Optional.empty() : Optional.of(s.mobKill());
    }

    public DistanceRule distance() {
        return current().distance();
    }

    /**
     * Tira el dado para la actividad: si gana (y no está en enfriamiento), suma los JP.
     * @return los JP ganados, o 0
     */
    public long tryEarn(UUID playerId, Activity activity, Reward reward) {
        if (reward.amount() <= 0 || reward.chance() <= 0) {
            return 0;
        }
        Settings s = current();
        long now = nanoTime.getAsLong();
        long cooldown = s.cooldowns().get(activity) * 1_000_000_000L;
        EnumMap<Activity, Long> last = lastEarned.get(playerId);
        Long lastTime = last == null ? null : last.get(activity);
        if (lastTime != null && now - lastTime < cooldown) {
            return 0;
        }
        double chance = reward.chance() * multiplier(s.tiers(), jp.getBalance(playerId));
        if (random.getAsDouble() >= chance) {
            return 0;
        }
        jp.add(playerId, reward.amount(), "obtención " + activity.key());
        if (cooldown > 0) {
            lastEarned.computeIfAbsent(playerId, id -> new EnumMap<>(Activity.class)).put(activity, now);
        }
        return reward.amount();
    }

    /**
     * JP fijos (sin dado ni tramo), con el mismo enfriamiento de la actividad: por ejemplo,
     * matar un infectado, que da una cantidad decidida por SYS-07 Recompensas.
     */
    @Override
    public long earnFixed(UUID playerId, String activity, long amount, String reason) {
        for (Activity value : Activity.values()) {
            if (value.key().equals(activity)) {
                return earnFixed(playerId, value, amount, reason);
            }
        }
        throw new IllegalArgumentException("No existe la actividad de JP '" + activity + "'.");
    }

    /** @return los JP ganados, o 0 (cantidad 0 o en enfriamiento) */
    public long earnFixed(UUID playerId, Activity activity, long amount, String reason) {
        if (amount <= 0) {
            return 0;
        }
        long now = nanoTime.getAsLong();
        long cooldown = current().cooldowns().get(activity) * 1_000_000_000L;
        EnumMap<Activity, Long> last = lastEarned.get(playerId);
        Long lastTime = last == null ? null : last.get(activity);
        if (lastTime != null && now - lastTime < cooldown) {
            return 0;
        }
        jp.add(playerId, amount, reason);
        if (cooldown > 0) {
            lastEarned.computeIfAbsent(playerId, id -> new EnumMap<>(Activity.class)).put(activity, now);
        }
        return amount;
    }

    /** Al desconectarse, para no acumular jugadores. */
    public void forget(UUID playerId) {
        lastEarned.remove(playerId);
    }

    /** Multiplicador del tramo del saldo: el último tramo cuyo "from" no supera el saldo. */
    static double multiplier(List<Tier> tiers, long balance) {
        double multiplier = tiers.getFirst().multiplier();
        for (Tier tier : tiers) {
            if (balance >= tier.from()) {
                multiplier = tier.multiplier();
            }
        }
        return multiplier;
    }

    private Settings current() {
        ConfigurationSection current = section.get();
        if (current != lastSection) { // otra sección = config.yml recargado
            lastSection = current;
            try {
                settings = parse(current);
            } catch (IllegalStateException e) {
                logger.warning(e.getMessage() + " Se siguen usando los valores anteriores de jp.earning.");
            }
        }
        return settings;
    }

    // --- Lectura de config.yml ---

    private Settings parse(ConfigurationSection earning) {
        Map<Activity, Integer> cooldowns = new HashMap<>();

        ConfigurationSection mining = required(earning, "mining", "jp.earning");
        cooldowns.put(Activity.MINING, (int) wholeNumber(mining, "cooldown", "jp.earning.mining", 0));
        ConfigurationSection groups = required(mining, "groups", "jp.earning.mining");
        Map<String, Reward> miningRewards = new HashMap<>();
        for (String group : groups.getKeys(false)) {
            String path = "jp.earning.mining.groups." + group;
            ConfigurationSection entry = required(groups, group, "jp.earning.mining.groups");
            Reward reward = reward(entry, path);
            for (String name : blocks(entry, "blocks", path)) {
                if (miningRewards.put(name, reward) != null) {
                    throw new IllegalStateException(name + " aparece en más de un grupo de jp.earning.mining.");
                }
            }
        }

        ConfigurationSection harvest = required(earning, "harvest", "jp.earning");
        cooldowns.put(Activity.HARVEST, (int) wholeNumber(harvest, "cooldown", "jp.earning.harvest", 0));
        Set<String> crops = new HashSet<>(blocks(harvest, "crops", "jp.earning.harvest"));

        ConfigurationSection mobKill = required(earning, "mob-kill", "jp.earning");
        cooldowns.put(Activity.MOB_KILL, (int) wholeNumber(mobKill, "cooldown", "jp.earning.mob-kill", 0));
        Set<SpawnReason> excluded = new HashSet<>();
        for (String raw : mobKill.getStringList("excluded-spawn-reasons")) {
            try {
                excluded.add(SpawnReason.valueOf(raw.trim().toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException e) {
                throw new IllegalStateException("'" + raw + "' en 'jp.earning.mob-kill.excluded-spawn-reasons' "
                        + "de config.yml no es un origen de aparición de Minecraft (por ejemplo, SPAWNER).");
            }
        }

        ConfigurationSection distance = required(earning, "distance", "jp.earning");
        cooldowns.put(Activity.DISTANCE, (int) wholeNumber(distance, "cooldown", "jp.earning.distance", 0));
        DistanceRule distanceRule = new DistanceRule(wholeNumber(distance, "every", "jp.earning.distance", 1),
                wholeNumber(distance, "max-per-second", "jp.earning.distance", 1),
                reward(distance, "jp.earning.distance"));

        return new Settings(tiers(earning), Map.copyOf(cooldowns), Map.copyOf(miningRewards), Set.copyOf(crops),
                reward(harvest, "jp.earning.harvest"), Set.copyOf(excluded), reward(mobKill, "jp.earning.mob-kill"),
                distanceRule);
    }

    private static List<Tier> tiers(ConfigurationSection earning) {
        List<Tier> tiers = new ArrayList<>();
        for (Map<?, ?> raw : earning.getMapList("balance-tiers")) {
            if (!(raw.get("from") instanceof Number from) || from.longValue() < 0
                    || from.doubleValue() != from.longValue()
                    || !(raw.get("multiplier") instanceof Number multiplier) || multiplier.doubleValue() < 0) {
                throw new IllegalStateException("Cada tramo de 'jp.earning.balance-tiers' de config.yml necesita "
                        + "from (entero de 0 o más) y multiplier (número de 0 o más).");
            }
            tiers.add(new Tier(from.longValue(), multiplier.doubleValue()));
        }
        tiers.sort(Comparator.comparingLong(Tier::from));
        if (tiers.isEmpty() || tiers.getFirst().from() != 0) {
            throw new IllegalStateException("'jp.earning.balance-tiers' de config.yml debe tener un tramo con from: 0.");
        }
        return List.copyOf(tiers);
    }

    private Reward reward(ConfigurationSection entry, String path) {
        Object chance = entry.get("chance");
        if (!(chance instanceof Number number) || number.doubleValue() < 0 || number.doubleValue() > 1) {
            throw new IllegalStateException("La clave '" + path + ".chance' de config.yml debe ser un número de 0 a 1"
                    + " (0.25 = 25 %).");
        }
        return new Reward(number.doubleValue(), wholeNumber(entry, "amount", path, 0));
    }

    private List<String> blocks(ConfigurationSection entry, String key, String path) {
        List<String> raw = entry.getStringList(key);
        if (raw.isEmpty()) {
            throw new IllegalStateException("La clave '" + path + "." + key + "' de config.yml debe ser una lista de bloques.");
        }
        List<String> names = new ArrayList<>();
        for (String name : raw) {
            names.add(blockName.apply(name.trim()).orElseThrow(() -> new IllegalStateException(
                    "'" + name + "' en '" + path + "." + key + "' de config.yml no es un bloque de Minecraft.")));
        }
        return names;
    }

    private static ConfigurationSection required(ConfigurationSection parent, String key, String path) {
        ConfigurationSection child = parent.getConfigurationSection(key);
        if (child == null) {
            throw new IllegalStateException("Falta la sección '" + path + "." + key + "' en config.yml.");
        }
        return child;
    }

    private static long wholeNumber(ConfigurationSection entry, String key, String path, long min) {
        Object value = entry.get(key);
        if (!(value instanceof Number number) || number.longValue() < min
                || number.doubleValue() != number.longValue()) {
            throw new IllegalStateException("La clave '" + path + "." + key
                    + "' de config.yml debe ser un número entero de " + min + " o más.");
        }
        return number.longValue();
    }
}
