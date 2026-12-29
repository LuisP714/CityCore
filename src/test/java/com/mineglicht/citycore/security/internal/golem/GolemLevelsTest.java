package com.mineglicht.citycore.security.internal.golem;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

class GolemLevelsTest {

    static final String LEVELS = """
            levels:
              1: { main-health: 200, secondary-count: 2, secondary-health: 80 }
              2: { main-health: 300, secondary-count: 3, secondary-health: 100 }
              3: { main-health: 420, secondary-count: 4, secondary-health: 120 }
            """;

    static GolemLevels levels(String yaml) {
        YamlConfiguration config = new YamlConfiguration();
        try {
            config.loadFromString(yaml);
        } catch (InvalidConfigurationException e) {
            throw new IllegalArgumentException(e);
        }
        return new GolemLevels(() -> config.getConfigurationSection("levels"));
    }

    @Test
    void leeLosNivelesYElMaximo() {
        GolemLevels levels = levels(LEVELS);
        levels.validate();
        assertEquals(3, levels.maxLevel());
        assertEquals(new GolemLevels.Stats(300, 3, 100), levels.stats(2));
    }

    @Test
    void laVidaDependeDeSiEsElPrincipal() {
        GolemLevels.Stats stats = levels(LEVELS).stats(1);
        assertEquals(200, stats.health(GolemFactory.MAIN_SLOT));
        assertEquals(80, stats.health(1));
        assertEquals(80, stats.health(2));
    }

    @Test
    void unNivelPorEncimaDelMaximoUsaElMaximo() {
        // Por ejemplo, si se quita un nivel de config.yml y una ciudad ya lo tenía.
        assertEquals(new GolemLevels.Stats(420, 4, 120), levels(LEVELS).stats(5));
    }

    @Test
    void elNivelUnoEsObligatorio() {
        GolemLevels levels = levels("""
                levels:
                  2: { main-health: 300, secondary-count: 3, secondary-health: 100 }
                """);
        assertMessage(levels, "falta el nivel 1");
    }

    @Test
    void losNivelesVanSeguidos() {
        GolemLevels levels = levels("""
                levels:
                  1: { main-health: 200, secondary-count: 2, secondary-health: 80 }
                  3: { main-health: 420, secondary-count: 4, secondary-health: 120 }
                """);
        assertMessage(levels, "seguidos");
    }

    @Test
    void laVidaDebeSerPositiva() {
        assertMessage(levels("""
                levels:
                  1: { main-health: 0, secondary-count: 2, secondary-health: 80 }
                """), "main-health del nivel 1");
        assertMessage(levels("""
                levels:
                  1: { main-health: 200, secondary-count: 2 }
                """), "secondary-health del nivel 1");
    }

    @Test
    void sinSecundariosEsValido() {
        GolemLevels levels = levels("""
                levels:
                  1: { main-health: 200, secondary-count: 0, secondary-health: 80 }
                """);
        levels.validate();
        assertEquals(0, levels.stats(1).secondaryCount());
        assertMessage(levels("""
                levels:
                  1: { main-health: 200, secondary-count: -1, secondary-health: 80 }
                """), "secondary-count del nivel 1");
    }

    @Test
    void unNivelQueNoEsNumeroFalla() {
        assertMessage(levels("""
                levels:
                  uno: { main-health: 200, secondary-count: 2, secondary-health: 80 }
                """), "no es un nivel");
    }

    private static void assertMessage(GolemLevels levels, String part) {
        IllegalStateException e = assertThrows(IllegalStateException.class, levels::validate);
        assertTrue(e.getMessage().contains(part), e.getMessage());
    }
}
