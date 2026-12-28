package com.mineglicht.citycore.ability.internal;

import java.util.Locale;

import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Mob;

/**
 * Lee los valores de una sección de abilities.yml con errores claros
 * ("abilities.muro.height de abilities.yml debe ser ..."). Todos los valores son
 * obligatorios: ningún número de juego queda en el código.
 */
public class SettingsReader {

    /** Ticks del servidor por segundo. No es un valor de juego. */
    static final int TICKS_PER_SECOND = 20;

    private final ConfigurationSection section;
    private final String path;

    /** @param path ruta de la sección dentro del archivo, para los errores (por ejemplo "abilities.muro") */
    public SettingsReader(ConfigurationSection section, String path) {
        this.section = section;
        this.path = path;
    }

    /** Segundos (0 o más, admite decimales), convertidos a ticks redondeando. */
    public long ticks(String key) {
        double seconds = number(key);
        if (seconds < 0) {
            throw error(key, "debe ser 0 o más (segundos)");
        }
        return Math.round(seconds * TICKS_PER_SECOND);
    }

    /** Segundos mayores que 0 convertidos a ticks (1 o más), como int: duraciones de efectos y entidades. */
    public int positiveTicks(String key) {
        long ticks = ticks(key);
        if (ticks < 1) {
            throw error(key, "debe ser mayor que 0 (segundos)");
        }
        return (int) Math.min(Integer.MAX_VALUE, ticks);
    }

    /** Número 0 o más (admite decimales). */
    public double nonNegative(String key) {
        double value = number(key);
        if (value < 0) {
            throw error(key, "debe ser 0 o más");
        }
        return value;
    }

    /** Entero 1 o más. */
    public int positiveInt(String key) {
        Object value = require(key);
        if (!(value instanceof Integer number) || number < 1) {
            throw error(key, "debe ser un número entero de 1 o más");
        }
        return number;
    }

    /** Número mayor que 0 (admite decimales). */
    public double positiveNumber(String key) {
        double value = number(key);
        if (value <= 0) {
            throw error(key, "debe ser mayor que 0");
        }
        return value;
    }

    /** Ángulo en grados, mayor que 0 y hasta 180 (por ejemplo, el cono de visión de Destello). */
    public double angle(String key) {
        double value = number(key);
        if (value <= 0 || value > 180) {
            throw error(key, "debe ser un ángulo en grados, mayor que 0 y hasta 180");
        }
        return value;
    }

    /** true o false. */
    public boolean bool(String key) {
        Object value = require(key);
        if (!(value instanceof Boolean bool)) {
            throw error(key, "debe ser true o false");
        }
        return bool;
    }

    /** Partícula simple, sin datos extra (por ejemplo ELECTRIC_SPARK o CAMPFIRE_COSY_SMOKE). */
    public Particle particle(String key) {
        Object value = require(key);
        Particle particle;
        try {
            particle = Particle.valueOf(String.valueOf(value).toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw error(key, "no es una partícula (por ejemplo ELECTRIC_SPARK)");
        }
        if (particle.getDataType() != Void.class) {
            throw error(key, "necesita datos extra; usa una partícula simple, como ELECTRIC_SPARK");
        }
        return particle;
    }

    /** Tipo de criatura con IA que se puede hacer aparecer (por ejemplo ZOMBIE). */
    public EntityType mobType(String key) {
        Object value = require(key);
        EntityType type;
        try {
            type = EntityType.valueOf(String.valueOf(value).toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            type = null;
        }
        if (type == null || !type.isSpawnable() || type.getEntityClass() == null
                || !Mob.class.isAssignableFrom(type.getEntityClass())) {
            throw error(key, "debe ser una criatura con IA (por ejemplo ZOMBIE)");
        }
        return type;
    }

    /** Material que es un bloque sólido y no cae (para bloques temporales: muros). */
    public Material solidBlock(String key) {
        Object value = require(key);
        Material material = value instanceof String name ? Material.matchMaterial(name) : null;
        if (material == null || !material.isBlock() || !material.isSolid() || material.hasGravity()) {
            throw error(key, "debe ser un bloque sólido que no caiga (por ejemplo STONE)");
        }
        return material;
    }

    private double number(String key) {
        Object value = require(key);
        if (!(value instanceof Number number)) {
            throw error(key, "debe ser un número");
        }
        return number.doubleValue();
    }

    private Object require(String key) {
        Object value = section.get(key);
        if (value == null) {
            throw error(key, "falta");
        }
        return value;
    }

    private IllegalStateException error(String key, String detail) {
        return new IllegalStateException("La clave '" + path + "." + key + "' de abilities.yml " + detail + ".");
    }
}
