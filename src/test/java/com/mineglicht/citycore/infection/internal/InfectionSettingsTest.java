package com.mineglicht.citycore.infection.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.Set;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.EntityType;
import org.junit.jupiter.api.Test;

import com.mineglicht.citycore.infection.internal.ThreatCalculator.Threat;

/** infection.yml, puntuación de amenaza y tirada del tier. */
class InfectionSettingsTest {

    static final String VALID = """
            worlds: [world]
            mobs: [zombie, SKELETON]
            player-radius: 64
            threat:
              city-distance: [300, 1500, 4000]
              jp-earned: [500, 2000, 5000]
              group-radius: 32
              group-size: [2, 3]
            chances:
              0: [5, 0, 0]
              2: [25, 5, 0]
              4: [30, 15, 5]
              6: [30, 25, 10]
            tiers:
              1:
                health-bonus: 25
                effects: {speed: 1}
              2:
                health-bonus: 50
                effects: {speed: 1, strength: 1}
              3:
                health-bonus: 100
                effects: {speed: 1, strength: 1, resistance: 1}
            reinforcements:
              calls:
                1: {chance: 20, min: 1, max: 1}
                2: {chance: 35, min: 1, max: 2}
                3: {chance: 50, min: 2, max: 3}
              tier: 1
              max-per-roll: 3
              min-distance: 3
              max-distance: 8
              height-range: 3
              spawn-attempts: 8
              nearby-radius: 24
              max-infected-nearby: 8
              player-cooldown: 30
              lost-target-time: 10
              check-every: 2
              sound: "minecraft:entity.evoker.prepare_summon"
            """;

    private static final Set<String> EFFECTS = Set.of("speed", "strength", "resistance");

    static InfectionSettings read(String text) throws InvalidConfigurationException {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString(text);
        return InfectionSettings.read(yaml, EFFECTS::contains);
    }

    private static void assertKeyError(String key, String text) {
        IllegalStateException error = assertThrows(IllegalStateException.class, () -> read(text));
        assertTrue(error.getMessage().contains("'" + key), error.getMessage());
    }

    @Test
    void leeTodo() throws Exception {
        InfectionSettings s = read(VALID);
        assertEquals(Set.of("world"), s.worlds());
        assertEquals(Set.of(EntityType.ZOMBIE, EntityType.SKELETON), s.mobs());
        assertEquals(List.of(300.0, 1500.0, 4000.0), s.cityDistance());
        assertEquals(8, s.maxScore());
        assertEquals(new InfectionSettings.Chances(25, 5, 0), s.chances().get(2));
        assertEquals(new InfectionSettings.Tier(50, Map.of("speed", 1, "strength", 1)), s.tiers().get(2));
    }

    @Test
    void rechazaValoresMal() {
        assertKeyError("mobs", VALID.replace("SKELETON", "PIEDRA"));
        assertKeyError("threat.city-distance", VALID.replace("[300, 1500, 4000]", "[1500, 300]"));
        assertKeyError("chances.4", VALID.replace("[30, 15, 5]", "[60, 40, 5]"));       // suma más de 100
        assertKeyError("chances", VALID.replace("  0: [5, 0, 0]\n", ""));                 // sin el 0
        assertKeyError("chances.9", VALID.replace("  6: [30, 25, 10]", "  9: [30, 25, 10]")); // más que el máximo
        assertKeyError("tiers.3.effects", VALID.replace("resistance: 1", "volar: 1"));
        assertKeyError("tiers.1.effects.speed", VALID.replace("effects: {speed: 1}", "effects: {speed: 0}"));
        assertThrows(IllegalStateException.class, () -> read(VALID.replace("  3:\n", "  4:\n")));
    }

    @Test
    void puntuacionPorTramos() throws Exception {
        InfectionSettings s = read(VALID);
        assertEquals(new Threat(0, 0, 0), ThreatCalculator.score(s, OptionalDouble.of(100), 0, 1));
        assertEquals(new Threat(1, 1, 1), ThreatCalculator.score(s, OptionalDouble.of(300), 500, 2));
        assertEquals(new Threat(2, 2, 2), ThreatCalculator.score(s, OptionalDouble.of(3999), 4999, 5));
        assertEquals(new Threat(3, 3, 2), ThreatCalculator.score(s, OptionalDouble.of(10_000), 9999, 3));
        // Mundo sin ciudades: lo más lejos posible.
        assertEquals(3, ThreatCalculator.score(s, OptionalDouble.empty(), 0, 1).city());
    }

    @Test
    void tiradaSegunLaTabla() throws Exception {
        InfectionSettings s = read(VALID);
        // Puntuación 4 o 5: tier 3 en [0, 5), tier 2 en [5, 20), tier 1 en [20, 50), normal en [50, 100).
        assertEquals(3, TierRoller.roll(s, 5, () -> 0.049));
        assertEquals(2, TierRoller.roll(s, 4, () -> 0.05));
        assertEquals(2, TierRoller.roll(s, 4, () -> 0.199));
        assertEquals(1, TierRoller.roll(s, 4, () -> 0.2));
        assertEquals(0, TierRoller.roll(s, 4, () -> 0.5));
        // Puntuación 1 usa la fila del 0: solo tier 1, un 5 %.
        assertEquals(1, TierRoller.roll(s, 1, () -> 0.04));
        assertEquals(0, TierRoller.roll(s, 1, () -> 0.05));
        // Puntuación 8 usa la fila del 6.
        assertEquals(3, TierRoller.roll(s, 8, () -> 0.09));
    }

    @Test
    void elInfectionYmlDelPluginEsValido() throws Exception {
        try (InputStream in = getClass().getClassLoader().getResourceAsStream("infection.yml")) {
            YamlConfiguration yaml = new YamlConfiguration();
            yaml.load(new InputStreamReader(in, StandardCharsets.UTF_8));
            InfectionSettings s = InfectionSettings.read(yaml, EFFECTS::contains);
            assertEquals(3, s.tiers().size());
        }
    }

    @Test
    void leeLosRefuerzos() throws Exception {
        InfectionSettings.Reinforcements r = read(VALID).reinforcements();
        assertEquals(new InfectionSettings.Call(35, 1, 2), r.calls().get(2));
        assertEquals(1, r.tier());
        assertEquals(600, r.playerCooldown());
        assertEquals(200, r.lostTargetTime());
        assertEquals(40, r.checkEvery());
    }

    @Test
    void rechazaRefuerzosMal() {
        assertKeyError("reinforcements.calls.3.max", VALID.replace("{chance: 50, min: 2, max: 3}",
                "{chance: 50, min: 3, max: 2}"));
        assertKeyError("reinforcements.calls.1.chance", VALID.replace("{chance: 20,", "{chance: 120,"));
        assertKeyError("reinforcements.tier", VALID.replace("  tier: 1\n", "  tier: 5\n"));
        assertKeyError("reinforcements.max-distance", VALID.replace("max-distance: 8", "max-distance: 2"));
        assertKeyError("reinforcements.sound", VALID.replace("minecraft:entity.evoker.prepare_summon", "sonido"));
        assertKeyError("reinforcements.check-every", VALID.replace("check-every: 2", "check-every: 0"));
    }
}
