package com.mineglicht.citycore.jp.internal;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Logger;

import org.bukkit.configuration.ConfigurationSection;

/**
 * Requisitos y costes de JP, leídos de config.yml.
 *
 * Minería (jp.mining): grupos de bloques con el mismo requisito y coste,
 *   jp.mining.hierro: { blocks: [IRON_ORE, DEEPSLATE_IRON_ORE], require: 10, cost: 1 }
 * Objetos (jp.items): grupos de herramientas, armas y armaduras con el requisito
 * para fabricarlos, equiparlos y usarlos, y el coste de fabricar cada uno,
 *   jp.items.diamante: { items: [DIAMOND_PICKAXE, ...], require: 50, craft-cost: 8 }
 * Lo que no aparece es libre (por ejemplo, el carbón o las herramientas de piedra).
 *
 * Rendimiento: se consulta en cada bloque roto, golpe o clic, así que cada tabla se
 * arma una vez y se guarda. Solo se vuelve a armar si cambia su sección de
 * config.yml (tras /cc reload, ConfigManager devuelve una sección nueva). Si la
 * nueva tiene un error, se avisa en la consola y se sigue usando la anterior.
 */
public class RequirementService {

    /** Requisito mínimo de saldo y coste de una acción (minar un bloque o fabricar un objeto). */
    public record Rule(long require, long cost) {
    }

    /** Resultado de comprobar una regla contra un saldo. */
    public enum Check {
        OK,
        /** No llega al requisito mínimo. */
        BELOW_REQUIREMENT,
        /** Llega al requisito, pero no tiene saldo para pagar el coste. */
        CANNOT_AFFORD
    }

    private final Table mining;
    private final Table items;

    /**
     * @param miningSection la sección jp.mining de config.yml (se pide en cada uso)
     * @param itemsSection  la sección jp.items de config.yml (se pide en cada uso)
     * @param blockName     nombre de bloque válido en forma canónica ("iron_ore" → "IRON_ORE"),
     *                      o vacío si no existe o no es un bloque
     * @param itemName      lo mismo para objetos ("diamond_pickaxe" → "DIAMOND_PICKAXE")
     */
    public RequirementService(Supplier<ConfigurationSection> miningSection,
                              Supplier<ConfigurationSection> itemsSection,
                              Function<String, Optional<String>> blockName,
                              Function<String, Optional<String>> itemName, Logger logger) {
        this.mining = new Table("jp.mining", "blocks", "cost", "un bloque", miningSection, blockName, logger);
        this.items = new Table("jp.items", "items", "craft-cost", "un objeto", itemsSection, itemName, logger);
    }

    /** Arma las tablas ya (al arrancar): si config.yml tiene un error, lanza IllegalStateException. */
    public void validate() {
        mining.validate();
        items.validate();
    }

    /** Regla del bloque (por nombre de Material, por ejemplo "IRON_ORE"), o vacío si es libre. */
    public Optional<Rule> miningRule(String material) {
        return Optional.ofNullable(mining.current().get(material));
    }

    /** Regla del objeto (por nombre de Material, por ejemplo "DIAMOND_PICKAXE"), o vacío si es libre. */
    public Optional<Rule> itemRule(String material) {
        return Optional.ofNullable(items.current().get(material));
    }

    /** Comprueba si un saldo cumple la regla una vez: llega al requisito y puede pagar el coste. */
    public static Check check(long balance, Rule rule) {
        return check(balance, rule, 1);
    }

    /** Lo mismo para varias unidades (fabricar con shift-click): el coste se multiplica. */
    public static Check check(long balance, Rule rule, long units) {
        if (balance < rule.require()) {
            return Check.BELOW_REQUIREMENT;
        }
        if (balance < totalCost(rule, units)) {
            return Check.CANNOT_AFFORD;
        }
        return Check.OK;
    }

    /** Coste de varias unidades, sin desbordar (si no cabe en un long, nadie puede pagarlo). */
    public static long totalCost(Rule rule, long units) {
        try {
            return Math.multiplyExact(rule.cost(), units);
        } catch (ArithmeticException e) {
            return Long.MAX_VALUE;
        }
    }

    /** Forma canónica de un nombre de material para las pruebas (sin servidor): mayúsculas. */
    static Optional<String> upperCase(String name) {
        return Optional.of(name.toUpperCase(Locale.ROOT));
    }

    /** Una tabla de reglas (jp.mining o jp.items): mismo formato, distintos nombres de clave. */
    private static final class Table {

        private final String path;
        private final String listKey;
        private final String costKey;
        private final String kind;
        private final Supplier<ConfigurationSection> section;
        private final Function<String, Optional<String>> materialName;
        private final Logger logger;

        private ConfigurationSection lastSection;
        private Map<String, Rule> rules = Map.of();

        Table(String path, String listKey, String costKey, String kind, Supplier<ConfigurationSection> section,
              Function<String, Optional<String>> materialName, Logger logger) {
            this.path = path;
            this.listKey = listKey;
            this.costKey = costKey;
            this.kind = kind;
            this.section = section;
            this.materialName = materialName;
            this.logger = logger;
        }

        void validate() {
            ConfigurationSection current = section.get();
            rules = parse(current);
            lastSection = current;
        }

        Map<String, Rule> current() {
            ConfigurationSection current = section.get();
            if (current != lastSection) { // otra sección = config.yml recargado
                lastSection = current;
                try {
                    rules = parse(current);
                } catch (IllegalStateException e) {
                    logger.warning(e.getMessage() + " Se siguen usando los valores anteriores de " + path + ".");
                }
            }
            return rules;
        }

        private Map<String, Rule> parse(ConfigurationSection current) {
            Map<String, Rule> parsed = new HashMap<>();
            for (String group : current.getKeys(false)) {
                String groupPath = path + "." + group;
                ConfigurationSection entry = current.getConfigurationSection(group);
                if (entry == null) {
                    throw new IllegalStateException("La clave '" + groupPath + "' de config.yml debe tener "
                            + listKey + ", require y " + costKey + ".");
                }
                Rule rule = new Rule(nonNegative(entry, "require", groupPath), nonNegative(entry, costKey, groupPath));
                List<String> names = entry.getStringList(listKey);
                if (names.isEmpty()) {
                    throw new IllegalStateException("La clave '" + groupPath + "." + listKey
                            + "' de config.yml debe ser una lista de materiales.");
                }
                for (String raw : names) {
                    String name = materialName.apply(raw.trim()).orElseThrow(() -> new IllegalStateException(
                            "'" + raw + "' en '" + groupPath + "." + listKey + "' de config.yml no es "
                                    + kind + " de Minecraft."));
                    if (parsed.put(name, rule) != null) {
                        throw new IllegalStateException(name + " aparece en más de un grupo de " + path + ".");
                    }
                }
            }
            return Map.copyOf(parsed);
        }

        private static long nonNegative(ConfigurationSection entry, String key, String path) {
            Object value = entry.get(key);
            if (!(value instanceof Number number) || number.longValue() < 0
                    || number.doubleValue() != number.longValue()) {
                throw new IllegalStateException("La clave '" + path + "." + key
                        + "' de config.yml debe ser un número entero de 0 o más.");
            }
            return number.longValue();
        }
    }
}
