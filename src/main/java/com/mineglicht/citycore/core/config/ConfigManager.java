package com.mineglicht.citycore.core.config;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Supplier;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

/**
 * Lectura de un archivo de configuración YAML: config.yml (core) y los archivos
 * propios de algunos módulos (economy.yml). Una instancia por archivo.
 *
 * Los módulos piden los valores aquí (por ejemplo getInt("siege.attack-timer"))
 * en lugar de escribir números en el código. Si falta una clave o tiene un tipo
 * incorrecto, se lanza un error claro: no hay valores por defecto escondidos en Java.
 */
public class ConfigManager {

    /** Nombre del archivo ("config.yml", "economy.yml"…), para los mensajes de error. */
    private final String fileName;
    private final Path file;
    private final Supplier<InputStream> bundledDefaults;

    // volatile: si un hilo asíncrono lee la configuración mientras se recarga,
    // ve la versión anterior completa o la nueva completa, nunca una mezcla.
    private volatile YamlConfiguration config;

    /**
     * @param file            ruta del archivo en la carpeta del plugin (su nombre sale en los errores)
     * @param bundledDefaults abre el archivo del mismo nombre que va dentro del .jar
     */
    public ConfigManager(Path file, Supplier<InputStream> bundledDefaults) {
        this.file = file;
        this.fileName = file.getFileName().toString();
        this.bundledDefaults = bundledDefaults;
    }

    /** Crea el archivo si no existe (copiando el del .jar) y lo lee. */
    public void load() {
        if (!Files.exists(file)) {
            copyBundledFile();
        }
        config = read();
    }

    /**
     * Vuelve a leer el archivo. Si tiene un error, lanza una excepción
     * y se sigue usando la configuración anterior.
     */
    public void reload() {
        config = read(); // si read() falla, esta asignación no ocurre
    }

    public int getInt(String path) {
        Object value = require(path);
        if (!(value instanceof Integer number)) {
            throw wrongType(path, "un número entero");
        }
        return number;
    }

    /** Entero que puede pasar de 2 147 483 647 (por ejemplo, cantidades de dinero). */
    public long getLong(String path) {
        Object value = require(path);
        if (!(value instanceof Integer) && !(value instanceof Long)) {
            throw wrongType(path, "un número entero");
        }
        return ((Number) value).longValue();
    }

    /** Acepta enteros y decimales: "8" y "8.5" son válidos. */
    public double getDouble(String path) {
        Object value = require(path);
        if (!(value instanceof Number number)) {
            throw wrongType(path, "un número");
        }
        return number.doubleValue();
    }

    public boolean getBoolean(String path) {
        Object value = require(path);
        if (!(value instanceof Boolean bool)) {
            throw wrongType(path, "true o false");
        }
        return bool;
    }

    public String getString(String path) {
        Object value = require(path);
        if (!(value instanceof String text)) {
            throw wrongType(path, "un texto");
        }
        return text;
    }

    /** Devuelve un grupo de claves, por ejemplo "territory.max-size-per-level". */
    public ConfigurationSection getSection(String path) {
        Object value = require(path);
        if (!(value instanceof ConfigurationSection section)) {
            throw wrongType(path, "una sección con claves dentro");
        }
        return section;
    }

    private Object require(String path) {
        if (config == null) {
            throw new IllegalStateException("La configuración aún no se ha cargado (falta llamar a load()).");
        }
        Object value = config.get(path);
        if (value == null) {
            throw new IllegalStateException("Falta la clave '" + path + "' en " + fileName + ".");
        }
        return value;
    }

    private IllegalStateException wrongType(String path, String expected) {
        return new IllegalStateException(
                "La clave '" + path + "' de " + fileName + " debe ser " + expected + ".");
    }

    /**
     * Lee el archivo en una configuración nueva. Además usa el del .jar
     * como respaldo: si al archivo del servidor le falta una clave añadida en una
     * versión posterior del plugin, se toma la del .jar.
     */
    private YamlConfiguration read() {
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.load(file.toFile());
        } catch (IOException | InvalidConfigurationException e) {
            // El mensaje de InvalidConfigurationException incluye la línea y columna del error.
            throw new IllegalStateException("No se pudo leer " + fileName + ": " + e.getMessage(), e);
        }

        YamlConfiguration defaults = new YamlConfiguration();
        try (Reader reader = new InputStreamReader(openBundled(), StandardCharsets.UTF_8)) {
            defaults.load(reader);
        } catch (IOException | InvalidConfigurationException e) {
            throw new IllegalStateException("El " + fileName + " del .jar está dañado: " + e.getMessage(), e);
        }
        yaml.setDefaults(defaults);
        return yaml;
    }

    private void copyBundledFile() {
        try (InputStream in = openBundled()) {
            Files.createDirectories(file.getParent());
            Files.copy(in, file);
        } catch (IOException e) {
            throw new IllegalStateException("No se pudo crear " + file + ": " + e.getMessage(), e);
        }
    }

    private InputStream openBundled() {
        InputStream in = bundledDefaults.get();
        if (in == null) {
            throw new IllegalStateException("No se encontró " + fileName + " dentro del .jar.");
        }
        return in;
    }
}
