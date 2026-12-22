package com.mineglicht.citycore.security.internal.golem;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import com.mineglicht.citycore.core.config.ConfigManager;
import com.mineglicht.citycore.core.message.MessageService;

/**
 * Crea las entidades de los Gólems y las reconoce.
 *
 * Cada Gólem lleva en su PDC su ciudad y su número (0 = principal). Así se
 * reconoce aunque el servidor se reinicie, sin depender de su nombre ni de su tipo.
 *
 * El tipo de entidad sale de config.yml (security.golems.main-entity y
 * secondary-entity; por defecto IRON_GOLEM), para poder cambiarlo sin tocar el código.
 */
public class GolemFactory {

    /** Número del Gólem principal; los secundarios van del 1 en adelante. */
    public static final int MAIN_SLOT = 0;

    /** Lo que dice el PDC de un Gólem: su ciudad y su número. */
    public record Tag(UUID cityId, int slot) {
    }

    /** Una posición en el plano (x, z). */
    public record Point(double x, double z) {
    }

    private final NamespacedKey cityKey;
    private final NamespacedKey slotKey;
    private final ConfigManager config;
    private final MessageService messages;

    public GolemFactory(Plugin plugin, ConfigManager config, MessageService messages) {
        this.cityKey = new NamespacedKey(plugin, "golem-city");
        this.slotKey = new NamespacedKey(plugin, "golem-slot");
        this.config = config;
        this.messages = messages;
    }

    /**
     * Crea el Gólem número {@code slot} de una ciudad en esa posición.
     * Todo se configura antes de añadirlo al mundo (nadie lo ve a medio preparar).
     *
     * @return la entidad, o vacío si otro plugin impidió que apareciera
     */
    public Optional<LivingEntity> spawn(UUID cityId, String cityName, int slot, Location at) {
        boolean main = slot == MAIN_SLOT;
        String kind = main ? "main" : "secondary"; // claves security.golems.main-* o secondary-*
        EntityType type = entityType(config, "security.golems." + kind + "-entity");
        double health = positive(config, "security.golems." + kind + "-health");
        Class<? extends LivingEntity> entityClass = type.getEntityClass().asSubclass(LivingEntity.class);

        LivingEntity entity = at.getWorld().spawn(at, entityClass, golem -> {
            PersistentDataContainer data = golem.getPersistentDataContainer();
            data.set(cityKey, PersistentDataType.STRING, cityId.toString());
            data.set(slotKey, PersistentDataType.INTEGER, slot);
            golem.customName(messages.get(main ? "golem.name.main" : "golem.name.secondary", "city", cityName));
            golem.setCustomNameVisible(true);
            // Se guarda con el chunk y no desaparece al alejarse los jugadores
            // (en 26.3 sustituye a setRemoveWhenFarAway, ya obsoleto).
            golem.setPersistent(true);
            AttributeInstance maxHealth = golem.getAttribute(Attribute.MAX_HEALTH);
            if (maxHealth != null) {
                maxHealth.setBaseValue(health);
                golem.setHealth(health);
            }
        });
        return entity.isValid() ? Optional.of(entity) : Optional.empty();
    }

    /** La ciudad y el número del Gólem, si la entidad es uno de nuestros Gólems. */
    public Optional<Tag> tagOf(Entity entity) {
        PersistentDataContainer data = entity.getPersistentDataContainer();
        String city = data.get(cityKey, PersistentDataType.STRING);
        Integer slot = data.get(slotKey, PersistentDataType.INTEGER);
        if (city == null || slot == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(new Tag(UUID.fromString(city), slot));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    /**
     * Posiciones de los secundarios: repartidos por igual en un círculo de radio
     * {@code radius} alrededor de (cx, cz), empezando por el este.
     */
    public static List<Point> ring(double cx, double cz, int count, double radius) {
        List<Point> points = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            double angle = 2 * Math.PI * i / count;
            points.add(new Point(cx + radius * Math.cos(angle), cz + radius * Math.sin(angle)));
        }
        return points;
    }

    /**
     * Tipo de entidad de una clave de config.yml ("IRON_GOLEM" o "iron_golem").
     * Debe ser una criatura viva que se pueda crear.
     */
    static EntityType entityType(ConfigManager config, String key) {
        String name = config.getString(key);
        NamespacedKey id = NamespacedKey.fromString(name.toLowerCase(Locale.ROOT));
        EntityType type = id == null ? null : Registry.ENTITY_TYPE.get(id);
        if (type == null || !type.isSpawnable() || type.getEntityClass() == null
                || !LivingEntity.class.isAssignableFrom(type.getEntityClass())) {
            throw new IllegalStateException("La clave '" + key + "' de config.yml debe ser una criatura viva "
                    + "(por ejemplo IRON_GOLEM), no '" + name + "'.");
        }
        return type;
    }

    /** Un número mayor que 0 de config.yml (vida, radios). */
    public static double positive(ConfigManager config, String key) {
        double value = config.getDouble(key);
        if (value <= 0) {
            throw new IllegalStateException("La clave '" + key + "' de config.yml debe ser mayor que 0.");
        }
        return value;
    }

    /** Cuántos secundarios tiene cada ciudad (0 o más). */
    public static int secondaryCount(ConfigManager config) {
        int value = config.getInt("security.golems.secondary-count");
        if (value < 0) {
            throw new IllegalStateException("La clave 'security.golems.secondary-count' de config.yml debe ser 0 o más.");
        }
        return value;
    }

    /** Comprueba todas las claves de security.golems (al arrancar, para ver los errores enseguida). */
    public static void validate(ConfigManager config) {
        entityType(config, "security.golems.main-entity");
        entityType(config, "security.golems.secondary-entity");
        positive(config, "security.golems.main-health");
        positive(config, "security.golems.secondary-health");
        positive(config, "security.golems.secondary-radius");
        positive(config, "security.golems.leash-radius");
        secondaryCount(config);
    }
}
