package com.mineglicht.citycore.reward.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import com.mineglicht.citycore.reward.internal.RewardSettings.Drop;
import com.mineglicht.citycore.reward.internal.RewardSettings.Range;

/** rewards.yml (SYS-07). */
class RewardSettingsTest {

    private static final String VALID = """
            infection:
              jp:
                1: {min: 1, max: 1}
                2: {min: 1, max: 2}
                3: {min: 2, max: 2}
                reinforcement: {min: 0, max: 1}
              drops:
                1: []
                2:
                  - {item: IRON_INGOT, chance: 20, min: 1, max: 2}
                3:
                  - {item: DIAMOND, chance: 5, min: 1, max: 1}
                  - {item: "custom:nucleo", chance: 10, min: 1, max: 1}
            """;

    // Material necesita el servidor: en las pruebas, una lista falsa de ítems.
    private static final Set<String> ITEMS = Set.of("iron_nugget", "iron_ingot", "gold_ingot", "diamond");

    private static RewardSettings read(String text) throws InvalidConfigurationException {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString(text);
        return RewardSettings.read(yaml, ITEMS::contains);
    }

    private static void assertKeyError(String key, String text) {
        IllegalStateException error = assertThrows(IllegalStateException.class, () -> read(text));
        assertTrue(error.getMessage().contains("'" + key), error.getMessage());
    }

    @Test
    void leeLasRecompensasDeInfeccion() throws Exception {
        RewardSettings.Infection r = read(VALID).infection();
        assertEquals(new Range(1, 2), r.jp().get(2));
        assertEquals(new Range(0, 1), r.reinforcementJp());
        assertEquals(List.of(), r.drops().get(1));
        assertEquals(List.of(new Drop("iron_ingot", 20, 1, 2)), r.drops().get(2));
        // La línea custom: se salta (los ítems personalizados llegan en el paso 8.1).
        assertEquals(List.of(new Drop("diamond", 5, 1, 1)), r.drops().get(3));
        assertEquals(1, r.skippedCustom());
    }

    @Test
    void rechazaValoresMal() {
        assertKeyError("infection.jp.2.max", VALID.replace("2: {min: 1, max: 2}", "2: {min: 2, max: 1}"));
        assertKeyError("infection.drops.2[1].item", VALID.replace("item: IRON_INGOT", "item: PIEDRA_MAGICA"));
        assertKeyError("infection.drops.3[1].chance", VALID.replace("chance: 5,", "chance: 150,"));
        assertKeyError("infection.jp.reinforcement", VALID.replace("reinforcement: {min: 0, max: 1}", ""));
        assertKeyError("infection", "otra: 1\n");
    }

    @Test
    void elRewardsYmlDelPluginEsValido() throws Exception {
        try (InputStream in = getClass().getClassLoader().getResourceAsStream("rewards.yml")) {
            YamlConfiguration yaml = new YamlConfiguration();
            yaml.load(new InputStreamReader(in, StandardCharsets.UTF_8));
            RewardSettings s = RewardSettings.read(yaml, ITEMS::contains);
            assertEquals(3, s.infection().jp().size());
        }
    }

    @Test
    void sorteoEntreMinimoYMaximo() {
        Range range = new Range(1, 2);
        for (int i = 0; i < 200; i++) {
            int value = range.roll();
            assertTrue(value >= 1 && value <= 2, "fuera del rango: " + value);
        }
        assertEquals(0, new Range(0, 0).roll());
    }
}
