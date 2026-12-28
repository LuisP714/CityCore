package com.mineglicht.citycore.ability.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.logging.Logger;

import org.bukkit.Particle;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import com.mineglicht.citycore.ability.internal.catalog.SlownessAbility;

class AbilityCatalogTest {

    private static final String VALID = """
            warning:
              sound: "minecraft:block.note_block.chime"
              particle: electric_spark
              particle-count: 20
            test-command:
              target-range: 20
            abilities:
              lentitud:
                cooldown: 8
                warning: 0.5
                duration: 3
                level: 2
              todavia-no-existe:
                cooldown: 1
            """;

    private final AbilityCatalog catalog = new AbilityCatalog(List.of(new SlownessAbility()),
            Logger.getLogger("test"));

    private static YamlConfiguration yaml(String text) throws InvalidConfigurationException {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString(text);
        return yaml;
    }

    @Test
    void leeLosValoresComunesYLosPropios() throws Exception {
        catalog.load(yaml(VALID));
        var loaded = catalog.get("lentitud").orElseThrow();
        assertEquals(160, loaded.common().cooldownTicks());
        assertEquals(10, loaded.common().warningTicks());
        assertEquals(new SlownessAbility.Settings(60, 1), loaded.settings());
        assertEquals(Particle.ELECTRIC_SPARK, catalog.warning().particle());
        assertEquals(20, catalog.testTargetRange());
    }

    @Test
    void ignoraLasQueNoEstanProgramadas() throws Exception {
        catalog.load(yaml(VALID));
        assertEquals(java.util.Set.of("lentitud"), catalog.ids());
    }

    @Test
    void sinConfigurarQuedaDesactivada() throws Exception {
        catalog.load(yaml(VALID.replace("  lentitud:", "  otra:")));
        assertTrue(catalog.get("lentitud").isEmpty());
    }

    @Test
    void unErrorMantieneLosValoresAnteriores() throws Exception {
        catalog.load(yaml(VALID));
        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> catalog.load(yaml(VALID.replace("level: 2", "level: 0"))));
        assertTrue(error.getMessage().contains("abilities.lentitud.level"), error.getMessage());
        assertEquals(1, catalog.get("lentitud").orElseThrow().settings() instanceof SlownessAbility.Settings s
                ? s.amplifier() : -1);
    }

    @Test
    void rechazaTiemposNegativosYFaltantes() throws Exception {
        assertThrows(IllegalStateException.class, () -> catalog.load(yaml(VALID.replace("cooldown: 8", "cooldown: -1"))));
        assertThrows(IllegalStateException.class, () -> catalog.load(yaml(VALID.replace("duration: 3", ""))));
    }

    @Test
    void rechazaSonidoYParticulaNoValidos() throws Exception {
        assertThrows(IllegalStateException.class,
                () -> catalog.load(yaml(VALID.replace("minecraft:block.note_block.chime", "chime"))));
        assertThrows(IllegalStateException.class,
                () -> catalog.load(yaml(VALID.replace("electric_spark", "no_existe"))));
        // DUST necesita color: no sirve para el aviso.
        assertThrows(IllegalStateException.class, () -> catalog.load(yaml(VALID.replace("electric_spark", "dust"))));
    }

    @Test
    void elAbilitiesYmlDelPluginEsValido() throws Exception {
        try (InputStream in = getClass().getClassLoader().getResourceAsStream("abilities.yml")) {
            YamlConfiguration yaml = new YamlConfiguration();
            yaml.load(new InputStreamReader(in, StandardCharsets.UTF_8));
            catalog.load(yaml);
        }
        assertFalse(catalog.ids().isEmpty());
    }
}
