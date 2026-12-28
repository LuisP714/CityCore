package com.mineglicht.citycore.progression.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import com.mineglicht.citycore.progression.internal.LevelRequirements.Requirement;

class LevelRequirementsTest {

    static final String LEVELS = """
            levels:
              1: { jp-requirement: { min-jp: 0,    percent: 0 },  max-golem-level: 1 }
              2: { jp-requirement: { min-jp: 500,  percent: 25 }, max-golem-level: 2 }
              3: { jp-requirement: { min-jp: 1500, percent: 30 }, max-golem-level: 3 }
            """;

    static LevelRequirements requirements(String yaml, int days) {
        YamlConfiguration config = new YamlConfiguration();
        try {
            config.loadFromString(yaml);
        } catch (InvalidConfigurationException e) {
            throw new IllegalArgumentException(e);
        }
        return new LevelRequirements(() -> config.getConfigurationSection("levels"), () -> days);
    }

    @Test
    void leeLosNivelesYElMaximo() {
        LevelRequirements levels = requirements(LEVELS, 14);
        levels.validate();
        assertEquals(3, levels.maxLevel());
        assertEquals(new Requirement(500, 25), levels.forLevel(2).orElseThrow());
        assertTrue(levels.forLevel(4).isEmpty());
    }

    @Test
    void elNumeroNecesarioSeRedondeaHaciaArriba() {
        Requirement r = new Requirement(4000, 35);
        assertEquals(2, r.requiredCitizens(3), "35 % de 3 = 1,05 → 2");
        assertEquals(5, r.requiredCitizens(12), "35 % de 12 = 4,2 → 5");
        assertEquals(7, r.requiredCitizens(20));
    }

    @Test
    void siPideJpHaceFaltaAlMenosUno() {
        Requirement r = new Requirement(500, 25);
        assertEquals(1, r.requiredCitizens(0), "Sin activos sigue haciendo falta 1");
        assertEquals(1, r.requiredCitizens(1));
    }

    @Test
    void sinRequisitoNoHaceFaltaNadie() {
        assertEquals(0, new Requirement(0, 0).requiredCitizens(10));
    }

    @Test
    void elNivelUnoEsObligatorio() {
        LevelRequirements levels = requirements("""
                levels:
                  2: { jp-requirement: { min-jp: 500, percent: 25 }, max-golem-level: 1 }
                """, 14);
        assertThrows(IllegalStateException.class, levels::validate);
    }

    @Test
    void losNivelesVanSeguidos() {
        LevelRequirements levels = requirements("""
                levels:
                  1: { jp-requirement: { min-jp: 0, percent: 0 }, max-golem-level: 1 }
                  3: { jp-requirement: { min-jp: 500, percent: 25 }, max-golem-level: 1 }
                """, 14);
        assertThrows(IllegalStateException.class, levels::validate);
    }

    @Test
    void rechazaPorcentajesYJpNoValidos() {
        assertThrows(IllegalStateException.class, requirements("""
                levels:
                  1: { jp-requirement: { min-jp: 0, percent: 120 }, max-golem-level: 1 }
                """, 14)::validate);
        assertThrows(IllegalStateException.class, requirements("""
                levels:
                  1: { jp-requirement: { min-jp: -1, percent: 0 }, max-golem-level: 1 }
                """, 14)::validate);
        assertThrows(IllegalStateException.class, requirements("""
                levels:
                  1: { min-jp: 0 }
                """, 14)::validate);
    }

    @Test
    void losDiasDeInactividadSonAlMenosUno() {
        assertThrows(IllegalStateException.class, requirements(LEVELS, 0)::validate);
    }

    @Test
    void nivelMaximoDelGolemPorNivelDeCiudad() {
        LevelRequirements levels = requirements(LEVELS, 14);
        assertEquals(1, levels.maxGolemLevel(1));
        assertEquals(3, levels.maxGolemLevel(3));
        assertEquals(3, levels.maxGolemLevel(7), "Por encima del máximo, el del nivel máximo");
    }

    @Test
    void elGolemNoSuperaElNivelDeLaCiudadNiBaja() {
        assertThrows(IllegalStateException.class, requirements("""
                levels:
                  1: { jp-requirement: { min-jp: 0, percent: 0 }, max-golem-level: 2 }
                """, 14)::validate);
        assertThrows(IllegalStateException.class, requirements("""
                levels:
                  1: { jp-requirement: { min-jp: 0, percent: 0 }, max-golem-level: 1 }
                  2: { jp-requirement: { min-jp: 0, percent: 0 }, max-golem-level: 2 }
                  3: { jp-requirement: { min-jp: 0, percent: 0 }, max-golem-level: 1 }
                """, 14)::validate);
        assertThrows(IllegalStateException.class, requirements("""
                levels:
                  1: { jp-requirement: { min-jp: 0, percent: 0 } }
                """, 14)::validate, "max-golem-level es obligatorio");
    }
}
