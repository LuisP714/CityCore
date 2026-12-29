package com.mineglicht.citycore.items.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import com.mineglicht.citycore.items.internal.ItemCatalog.ItemDefinition;

/** items.yml: lectura y errores (sin servidor: los materiales se comprueban con una lista falsa). */
class ItemCatalogTest {

    /** Materiales "de Minecraft" para las pruebas. */
    private static final Predicate<String> MATERIALS = Set.of("paper", "stick", "diamond")::contains;

    private static ItemCatalog read(String yaml) {
        YamlConfiguration config = new YamlConfiguration();
        try {
            config.loadFromString(yaml);
        } catch (InvalidConfigurationException e) {
            throw new IllegalArgumentException(e);
        }
        return ItemCatalog.read(config, MATERIALS);
    }

    @Test
    void leeUnItemCompleto() {
        ItemCatalog catalog = read("""
                items:
                  llave:
                    material: STICK
                    model: citycore:llave
                    name: "<gold>Llave"
                    lore: ["<gray>Abre cosas", "<gray>de la ciudad"]
                """);
        assertEquals(new ItemDefinition("llave", "STICK", "citycore:llave", "<gold>Llave",
                List.of("<gray>Abre cosas", "<gray>de la ciudad")), catalog.get("llave").orElseThrow());
    }

    @Test
    void modelYLoreSonOpcionales() {
        ItemDefinition item = read("""
                items:
                  gema: { material: diamond, name: "Gema" }
                """).get("gema").orElseThrow();
        assertNull(item.model());
        assertTrue(item.lore().isEmpty());
    }

    @Test
    void losIdsQuedanEnOrdenAlfabetico() {
        ItemCatalog catalog = read("""
                items:
                  zeta: { material: PAPER, name: "Z" }
                  alfa: { material: PAPER, name: "A" }
                """);
        assertEquals(List.of("alfa", "zeta"), List.copyOf(catalog.items().keySet()));
    }

    @Test
    void sinItemsEsValido() {
        assertTrue(read("items: {}").items().isEmpty());
    }

    @Test
    void faltaLaSeccion() {
        assertMessage("otra: 1", "falta la sección");
    }

    @Test
    void elIdSoloLlevaMinusculasNumerosYGuiones() {
        assertMessage("""
                items:
                  Llave: { material: STICK, name: "Llave" }
                """, "items.Llave");
        assertMessage("""
                items:
                  llave roja: { material: STICK, name: "Llave" }
                """, "el id solo puede");
    }

    @Test
    void elMaterialDebeExistir() {
        assertMessage("""
                items:
                  llave: { material: ESPADA, name: "Llave" }
                """, "items.llave.material");
        assertMessage("""
                items:
                  llave: { name: "Llave" }
                """, "items.llave.material");
    }

    @Test
    void elModeloDebeSerNamespaceYRuta() {
        assertMessage("""
                items:
                  llave: { material: STICK, model: llave, name: "Llave" }
                """, "items.llave.model");
        assertMessage("""
                items:
                  llave: { material: STICK, model: "CityCore:Llave", name: "Llave" }
                """, "items.llave.model");
        // Con subcarpetas, también vale.
        assertEquals("citycore:items/llave", read("""
                items:
                  llave: { material: STICK, model: citycore:items/llave, name: "Llave" }
                """).get("llave").orElseThrow().model());
    }

    @Test
    void elNombreEsObligatorio() {
        assertMessage("""
                items:
                  llave: { material: STICK, name: "  " }
                """, "items.llave.name");
    }

    @Test
    void elLoreDebeSerUnaLista() {
        assertMessage("""
                items:
                  llave: { material: STICK, name: "Llave", lore: "una sola línea" }
                """, "items.llave.lore");
    }

    @Test
    void unItemQueNoEsSeccionFalla() {
        assertMessage("""
                items:
                  llave: STICK
                """, "debe ser una sección");
    }

    @Test
    void elItemsYmlDelPluginEsValido() throws IOException {
        try (InputStream in = getClass().getClassLoader().getResourceAsStream(ItemCatalog.FILE)) {
            YamlConfiguration config = YamlConfiguration.loadConfiguration(
                    new InputStreamReader(in, StandardCharsets.UTF_8));
            ItemCatalog catalog = ItemCatalog.read(config, MATERIALS);
            assertTrue(catalog.get("prueba").isPresent());
        }
    }

    private static void assertMessage(String yaml, String part) {
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> read(yaml));
        assertTrue(e.getMessage().contains(part), e.getMessage());
    }
}
