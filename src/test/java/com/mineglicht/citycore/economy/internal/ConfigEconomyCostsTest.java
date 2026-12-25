package com.mineglicht.citycore.economy.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.nio.file.Path;
import java.util.OptionalLong;
import java.util.function.Supplier;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.mineglicht.citycore.core.config.ConfigManager;

class ConfigEconomyCostsTest {

    @TempDir
    Path folder;

    private YamlConfiguration yaml;
    private ConfigEconomyCosts costs;

    @BeforeEach
    void setUp() {
        yaml = new YamlConfiguration();
        yaml.set("costs.expansion-price-per-block.1", 8);
        yaml.set("costs.expansion-price-per-block.3", 6.5);
        yaml.set("costs.city-level.2", 27000);
        yaml.set("costs.golem-level.2", 13500);
        costs = new ConfigEconomyCosts(() -> yaml.getConfigurationSection("costs"));
        costs.refresh();
    }

    @Test
    void precioPorBloqueSegunElNivel() {
        assertEquals(8, costs.expansionPricePerBlock(1));
        assertEquals(8, costs.expansionPricePerBlock(2), "El nivel 2 no está: se usa el 1");
        assertEquals(6.5, costs.expansionPricePerBlock(3));
        assertEquals(6.5, costs.expansionPricePerBlock(10), "Por encima: el más alto definido");
    }

    @Test
    void costesDeNivel() {
        assertEquals(OptionalLong.of(27000), costs.cityLevelCost(2));
        assertEquals(OptionalLong.empty(), costs.cityLevelCost(3), "Nivel sin precio: no se puede subir");
        assertEquals(OptionalLong.of(13500), costs.golemLevelCost(2));
        assertEquals(OptionalLong.empty(), costs.golemLevelCost(1));
    }

    @Test
    void elNivelUnoDelPrecioEsObligatorio() {
        yaml.set("costs.expansion-price-per-block.1", null);
        IllegalStateException e = assertThrows(IllegalStateException.class, costs::refresh);
        assertTrue(e.getMessage().contains("nivel 1"), e.getMessage());
    }

    @Test
    void valoresInvalidosSeRechazan() {
        yaml.set("costs.expansion-price-per-block.2", -1);
        assertThrows(IllegalStateException.class, costs::refresh);
        yaml.set("costs.expansion-price-per-block.2", 7);

        yaml.set("costs.city-level.3", 80000.5);
        assertThrows(IllegalStateException.class, costs::refresh, "Los costes no llevan decimales");
        yaml.set("costs.city-level.3", 80000);

        yaml.set("costs.golem-level.cero", 1);
        assertThrows(IllegalStateException.class, costs::refresh, "La clave debe ser un nivel");
        yaml.set("costs.golem-level.cero", null);

        yaml.set("costs.golem-level", null);
        assertThrows(IllegalStateException.class, costs::refresh, "Falta una tabla");
    }

    @Test
    void unErrorAlRecargarMantieneLosCostesAnteriores() {
        yaml.set("costs.city-level.2", "mucho");
        assertThrows(IllegalStateException.class, costs::refresh);
        assertEquals(OptionalLong.of(27000), costs.cityLevelCost(2));
    }

    @Test
    void sinCargarFalla() {
        ConfigEconomyCosts empty = new ConfigEconomyCosts(() -> yaml.getConfigurationSection("costs"));
        assertThrows(IllegalStateException.class, () -> empty.expansionPricePerBlock(1));
    }

    /** El economy.yml real del plugin se carga sin errores y tiene los tres niveles de la propuesta. */
    @Test
    void elEconomyDelPluginEsValido() {
        Supplier<InputStream> real = () -> getClass().getResourceAsStream("/economy.yml");
        ConfigManager config = new ConfigManager(folder.resolve("economy.yml"), real);
        config.load();
        ConfigEconomyCosts plugin = new ConfigEconomyCosts(() -> config.getSection("costs"));
        plugin.refresh();
        assertTrue(plugin.expansionPricePerBlock(1) > 0);
        assertFalse(plugin.cityLevelCost(2).isEmpty());
        assertFalse(plugin.golemLevelCost(2).isEmpty());
    }

    @Test
    void losErroresDicenElNombreDelArchivo() {
        Supplier<InputStream> real = () -> getClass().getResourceAsStream("/economy.yml");
        ConfigManager config = new ConfigManager(folder.resolve("economy.yml"), real);
        config.load();
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> config.getInt("no.existe"));
        assertTrue(e.getMessage().contains("economy.yml"), e.getMessage());
    }
}
