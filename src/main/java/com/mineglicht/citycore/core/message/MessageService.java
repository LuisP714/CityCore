package com.mineglicht.citycore.core.message;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.logging.Logger;

import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.ComponentLike;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;

/**
 * Textos que ve el jugador, leídos de messages.yml en formato MiniMessage
 * (colores como &lt;red&gt; o &lt;#ff8800&gt;, &lt;bold&gt;, &lt;gradient:...&gt;...).
 *
 * Cada mensaje tiene una clave ("expand.success") y valores con nombre
 * ("city", "Lugo") que rellenan &lt;city&gt; en el texto. Los valores se insertan
 * SIN interpretar: un nombre de ciudad con etiquetas no puede colar formato.
 * &lt;prefix&gt; se sustituye por la clave "prefix" en cualquier mensaje.
 *
 * Si a messages.yml le falta una clave, se usa la del messages.yml del .jar.
 * Un mensaje vacío ("") no se envía: así se puede desactivar.
 *
 * Los mensajes de la consola (logs) no pasan por aquí: son para el administrador del servidor.
 */
public class MessageService {

    private static final String FILE_NAME = "messages.yml";
    private static final String PREFIX = "prefix";

    private final Path file;
    private final Supplier<InputStream> bundledDefaults;
    private final Logger logger;
    private final MiniMessage miniMessage = MiniMessage.miniMessage();
    /** Claves que no existen ni en el .jar: se avisa una sola vez por clave. */
    private final Set<String> warnedMissing = ConcurrentHashMap.newKeySet();

    // volatile: igual que en ConfigManager, una recarga cambia todo de golpe.
    private volatile YamlConfiguration messages;

    /**
     * @param file            ruta de messages.yml en la carpeta del plugin
     * @param bundledDefaults abre el messages.yml que va dentro del .jar
     */
    public MessageService(Path file, Supplier<InputStream> bundledDefaults, Logger logger) {
        this.file = file;
        this.bundledDefaults = bundledDefaults;
        this.logger = logger;
    }

    /** Crea messages.yml si no existe (copiando el del .jar) y lo lee. */
    public void load() {
        if (!Files.exists(file)) {
            copyBundledFile();
        }
        messages = read();
    }

    /** Vuelve a leer messages.yml. Si tiene un error, lanza una excepción y se siguen usando los anteriores. */
    public void reload() {
        messages = read();
    }

    /**
     * Mensaje listo para enviar.
     *
     * @param placeholders pares nombre, valor: ("city", "Lugo", "cost", 4000).
     *                     Un valor Component se inserta tal cual (con su formato).
     */
    public Component get(String key, Object... placeholders) {
        return miniMessage.deserialize(text(key), resolver(placeholders));
    }

    /** Envía el mensaje, salvo que en messages.yml esté vacío. */
    public void send(CommandSender to, String key, Object... placeholders) {
        if (!text(key).isEmpty()) {
            to.sendMessage(get(key, placeholders));
        }
    }

    /**
     * Envía el mensaje a la barra de acción (el texto sobre la barra de inventario):
     * para avisos frecuentes que no deben llenar el chat. Vacío = no se envía.
     */
    public void actionBar(Player to, String key, Object... placeholders) {
        if (!text(key).isEmpty()) {
            to.sendActionBar(get(key, placeholders));
        }
    }

    /** true si la clave existe (en messages.yml o en el del .jar). */
    public boolean has(String key) {
        return requireLoaded().isString(key);
    }

    private String text(String key) {
        String text = requireLoaded().getString(key);
        if (text == null) {
            if (warnedMissing.add(key)) {
                logger.warning("Falta el mensaje '" + key + "' en " + FILE_NAME + ".");
            }
            return key; // mejor ver la clave que no ver nada
        }
        return text;
    }

    private TagResolver resolver(Object... placeholders) {
        if (placeholders.length % 2 != 0) {
            throw new IllegalArgumentException("Los valores del mensaje van por pares nombre, valor.");
        }
        List<TagResolver> resolvers = new ArrayList<>();
        // El prefijo lo escribe el administrador: sí se interpreta su formato.
        resolvers.add(Placeholder.parsed(PREFIX, requireLoaded().getString(PREFIX, "")));
        for (int i = 0; i < placeholders.length; i += 2) {
            String name = String.valueOf(placeholders[i]);
            Object value = placeholders[i + 1];
            resolvers.add(value instanceof ComponentLike component
                    ? Placeholder.component(name, component)
                    : Placeholder.unparsed(name, String.valueOf(value)));
        }
        return TagResolver.resolver(resolvers);
    }

    private YamlConfiguration requireLoaded() {
        YamlConfiguration current = messages;
        if (current == null) {
            throw new IllegalStateException("Los mensajes aún no se han cargado (falta llamar a load()).");
        }
        return current;
    }

    /** Lee el archivo y usa el messages.yml del .jar como respaldo de las claves que falten. */
    private YamlConfiguration read() {
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.load(file.toFile());
        } catch (IOException | InvalidConfigurationException e) {
            throw new IllegalStateException("No se pudo leer " + FILE_NAME + ": " + e.getMessage(), e);
        }
        YamlConfiguration defaults = new YamlConfiguration();
        try (Reader reader = new InputStreamReader(openBundled(), StandardCharsets.UTF_8)) {
            defaults.load(reader);
        } catch (IOException | InvalidConfigurationException e) {
            throw new IllegalStateException("El " + FILE_NAME + " del .jar está dañado: " + e.getMessage(), e);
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
            throw new IllegalStateException("No se encontró " + FILE_NAME + " dentro del .jar.");
        }
        return in;
    }
}
