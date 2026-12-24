package com.mineglicht.citycore.core.config;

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
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import java.util.logging.Logger;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.mineglicht.citycore.jp.internal.JpEarningEngine;
import com.mineglicht.citycore.jp.internal.RequirementService;

class ConfigManagerTest {

    // JUnit crea una carpeta temporal vacía para cada prueba.
    @TempDir
    Path folder;

    private static Supplier<InputStream> bundled(String yaml) {
        return () -> new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8));
    }

    private ConfigManager managerWithFile(String fileContent, String bundledContent) throws IOException {
        Path file = folder.resolve("config.yml");
        Files.writeString(file, fileContent);
        ConfigManager manager = new ConfigManager(file, bundled(bundledContent));
        manager.load();
        return manager;
    }

    @Test
    void siNoExisteCopiaElDelJar() throws IOException {
        Path file = folder.resolve("CITYCORE").resolve("config.yml");
        ConfigManager manager = new ConfigManager(file, bundled("a: 5\n"));

        manager.load();

        assertTrue(Files.exists(file));
        assertEquals("a: 5\n", Files.readString(file));
        assertEquals(5, manager.getInt("a"));
    }

    @Test
    void leeCadaTipoDeValor() throws IOException {
        ConfigManager manager = managerWithFile("""
                numero: 8
                decimal: 2.5
                activo: true
                nombre: Capital
                tamanos:
                  1: { width: 100, length: 100 }
                """, "{}");

        assertEquals(8, manager.getInt("numero"));
        assertEquals(8.0, manager.getDouble("numero"));
        assertEquals(2.5, manager.getDouble("decimal"));
        assertTrue(manager.getBoolean("activo"));
        assertEquals("Capital", manager.getString("nombre"));
        ConfigurationSection section = manager.getSection("tamanos");
        assertEquals(100, section.getInt("1.width"));
    }

    @Test
    void claveQueFaltaDaErrorClaro() throws IOException {
        ConfigManager manager = managerWithFile("a: 1\n", "{}");

        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> manager.getInt("siege.attack-timer"));

        assertEquals("Falta la clave 'siege.attack-timer' en config.yml.", e.getMessage());
    }

    @Test
    void tipoIncorrectoDaErrorClaro() throws IOException {
        ConfigManager manager = managerWithFile("a: hola\n", "{}");

        IllegalStateException e = assertThrows(IllegalStateException.class, () -> manager.getInt("a"));

        assertEquals("La clave 'a' de config.yml debe ser un número entero.", e.getMessage());
    }

    @Test
    void claveQueFaltaEnElArchivoSeTomaDelJar() throws IOException {
        ConfigManager manager = managerWithFile("a: 1\n", "a: 99\nnueva: 7\n");

        assertEquals(1, manager.getInt("a"), "Manda el valor del archivo del servidor");
        assertEquals(7, manager.getInt("nueva"), "Si falta en el servidor, se usa el del .jar");
    }

    @Test
    void reloadLeeLosCambios() throws IOException {
        ConfigManager manager = managerWithFile("a: 1\n", "{}");
        Files.writeString(folder.resolve("config.yml"), "a: 2\n");

        manager.reload();

        assertEquals(2, manager.getInt("a"));
    }

    @Test
    void reloadConErrorConservaLaConfiguracionAnterior() throws IOException {
        ConfigManager manager = managerWithFile("a: 1\n", "{}");
        Files.writeString(folder.resolve("config.yml"), "a: [sin cerrar\n");

        IllegalStateException e = assertThrows(IllegalStateException.class, manager::reload);

        assertTrue(e.getMessage().startsWith("No se pudo leer config.yml"));
        assertEquals(1, manager.getInt("a"));
    }

    @Test
    void loadConArchivoRotoFalla() throws IOException {
        Path file = folder.resolve("config.yml");
        Files.writeString(file, "a:\n\t- tabulador\n");
        ConfigManager manager = new ConfigManager(file, bundled("{}"));

        assertThrows(IllegalStateException.class, manager::load);
    }

    /** Comprueba que el config.yml real del plugin tiene todas las claves de la especificación. */
    @Test
    void elConfigDelPluginTieneLasClavesDeLaEspecificacion() throws IOException {
        Supplier<InputStream> real = () -> getClass().getResourceAsStream("/config.yml");
        ConfigManager manager = new ConfigManager(folder.resolve("config.yml"), real);
        manager.load();

        manager.getInt("storage.save-interval");
        manager.getString("storage.file");
        manager.getInt("cities.max-cities");
        manager.getInt("cities.capacity");
        manager.getInt("cities.deletion-timeout");
        manager.getInt("territory.initial-width");
        manager.getInt("territory.initial-length");
        assertFalse(manager.getSection("territory.max-size-per-level").getKeys(false).isEmpty());
        manager.getInt("territory.min-distance");
        manager.getBoolean("territory.outline.show-on-change");
        manager.getInt("territory.outline.duration");
        manager.getInt("territory.outline.spacing");
        manager.getInt("expansion.max-per-command");
        manager.getDouble("expansion.price-per-block");
        assertFalse(manager.getSection("region").getStringList("siege-open-flags").isEmpty());
        assertFalse(manager.getSection("residence").getStringList("protection-flags").isEmpty());
        manager.getSection("jp");
        manager.getInt("jp.notice-cooldown");
        // Los nombres de jp.mining y jp.items existen en Minecraft (un error al balancear se ve al compilar).
        new RequirementService(() -> manager.getSection("jp.mining"), () -> manager.getSection("jp.items"),
                name -> Optional.ofNullable(Material.matchMaterial(name)).map(Enum::name),
                name -> Optional.ofNullable(Material.matchMaterial(name)).map(Enum::name),
                Logger.getLogger("ConfigManagerTest")).validate();
        // jp.earning se lee sin errores y sus nombres existen en Minecraft.
        new JpEarningEngine(null, () -> manager.getSection("jp.earning"),
                name -> Optional.ofNullable(Material.matchMaterial(name)).map(Enum::name), Math::random,
                System::nanoTime, Logger.getLogger("ConfigManagerTest")).validate();
        assertEquals(600, manager.getInt("siege.attack-timer"));
        manager.getInt("siege.vulnerability");
        manager.getInt("siege.cooldown-defenders-win");
        manager.getInt("siege.cooldown-attackers-win");

        ConfigurationSection level1 = manager.getSection("territory.max-size-per-level.1");
        assertEquals(Set.of("width", "length"), level1.getKeys(false));
    }
}
