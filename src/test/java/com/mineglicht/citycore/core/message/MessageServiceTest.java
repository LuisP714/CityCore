package com.mineglicht.citycore.core.message;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;
import java.util.function.Supplier;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.mineglicht.citycore.cities.api.CityState;
import com.mineglicht.citycore.cities.internal.CityDeletionCoordinator;
import com.mineglicht.citycore.cities.territory.api.Direction;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

class MessageServiceTest {

    private static final Logger LOGGER = Logger.getLogger("MessageServiceTest");

    @TempDir
    Path folder;

    private static Supplier<InputStream> bundled(String yaml) {
        return () -> new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8));
    }

    private MessageService service(String file, String bundled) throws IOException {
        Path path = folder.resolve("messages.yml");
        Files.writeString(path, file);
        MessageService messages = new MessageService(path, bundled(bundled), LOGGER);
        messages.load();
        return messages;
    }

    private static String plain(Component component) {
        return PlainTextComponentSerializer.plainText().serialize(component);
    }

    @Test
    void rellenaValoresYPrefijo() throws IOException {
        MessageService messages = service("""
                prefix: "[CC] "
                expand:
                  success: "<prefix><green><city> por <cost>"
                """, "{}");
        Component result = messages.get("expand.success", "city", "Lugo", "cost", 4000);
        assertEquals("[CC] Lugo por 4000", plain(result));
    }

    @Test
    void aplicaColores() throws IOException {
        MessageService messages = service("a: \"<red>hola\"", "{}");
        Component result = messages.get("a");
        // El color puede quedar en el componente o en su hijo, según cómo lo arme MiniMessage.
        boolean red = NamedTextColor.RED.equals(result.color())
                || result.children().stream().anyMatch(c -> NamedTextColor.RED.equals(c.color()));
        assertTrue(red);
    }

    @Test
    void unNombreConEtiquetasNoSeInterpreta() throws IOException {
        MessageService messages = service("a: \"Ciudad <city>\"", "{}");
        Component result = messages.get("a", "city", "<red><bold>Hack");
        assertEquals("Ciudad <red><bold>Hack", plain(result), "Se ve el texto tal cual, sin formato");
    }

    @Test
    void unaEtiquetaDesconocidaSeVeComoTexto() throws IOException {
        // Algunos mensajes muestran "/cc info <clave>": <clave> no es un color ni un valor.
        MessageService messages = service("a: \"Uso: /cc info <clave>\"", "{}");
        assertEquals("Uso: /cc info <clave>", plain(messages.get("a")));
    }

    @Test
    void siFaltaLaClaveUsaLaDelJar() throws IOException {
        MessageService messages = service("{}", "a: \"del jar\"");
        assertEquals("del jar", plain(messages.get("a")));
        assertTrue(messages.has("a"));
    }

    @Test
    void siNoExisteEnNingunSitioMuestraLaClave() throws IOException {
        MessageService messages = service("{}", "{}");
        assertEquals("no.existe", plain(messages.get("no.existe")));
        assertFalse(messages.has("no.existe"));
    }

    @Test
    void recargaYSiFallaMantieneLosAnteriores() throws IOException {
        MessageService messages = service("a: \"uno\"", "{}");
        Files.writeString(folder.resolve("messages.yml"), "a: \"dos\"");
        messages.reload();
        assertEquals("dos", plain(messages.get("a")));

        Files.writeString(folder.resolve("messages.yml"), "a: [roto");
        assertThrows(IllegalStateException.class, messages::reload);
        assertEquals("dos", plain(messages.get("a")));
    }

    @Test
    void valoresImpares() throws IOException {
        MessageService messages = service("a: \"x\"", "{}");
        assertThrows(IllegalArgumentException.class, () -> messages.get("a", "city"));
    }

    /**
     * Toda clave que el código usa existe en el messages.yml del plugin. Busca en
     * src/main/java las claves escritas como texto en send(...), actionBar(...), get(...) y
     * new CityException(...), y añade las que se forman a partir de un enum.
     */
    @Test
    void elMessagesYmlDelPluginTieneTodasLasClaves() throws IOException {
        MessageService messages = new MessageService(folder.resolve("messages.yml"),
                () -> MessageServiceTest.class.getResourceAsStream("/messages.yml"), LOGGER);
        messages.load();

        Pattern literalKey = Pattern.compile("(?:(?:send|actionBar)\\([a-z]+, |get\\(|CityException\\(|\\? |: )\"([a-z-]+(?:\\.[a-z-]+)+)\"");
        TreeSet<String> keys = new TreeSet<>();
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            for (Path file : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                Matcher matcher = literalKey.matcher(Files.readString(file));
                while (matcher.find()) {
                    keys.add(matcher.group(1));
                }
            }
        }
        assertTrue(keys.size() > 50, "La búsqueda encontró las claves (" + keys.size() + ")");
        for (CityState state : CityState.values()) {
            keys.add("state." + state.name().toLowerCase(Locale.ROOT).replace('_', '-'));
        }
        for (Direction direction : Direction.values()) {
            keys.add("direction." + direction.name().toLowerCase(Locale.ROOT));
        }
        for (CityDeletionCoordinator.Reason reason : CityDeletionCoordinator.Reason.values()) {
            keys.add("delete.failure." + reason.name().toLowerCase(Locale.ROOT).replace('_', '-'));
        }

        List<String> missing = new ArrayList<>();
        for (String key : keys) {
            if (!messages.has(key)) {
                missing.add(key);
            }
        }
        assertEquals(List.of(), missing, "Claves que faltan en messages.yml");
    }
}
