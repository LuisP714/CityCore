package com.mineglicht.citycore.jp.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Logger;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.mineglicht.citycore.jp.internal.JpEarningEngine.Activity;
import com.mineglicht.citycore.jp.internal.JpEarningEngine.Reward;
import com.mineglicht.citycore.jp.internal.JpEarningEngine.Tier;

class JpEarningEngineTest {

    private static final Logger LOGGER = Logger.getLogger("JpEarningEngineTest");
    private static final UUID ANA = UUID.randomUUID();
    private static final long SECOND = 1_000_000_000L;

    private static final String CONFIG = """
            balance-tiers:
              - { from: 100, multiplier: 0.5 }
              - { from: 0, multiplier: 1.0 }
            mining:
              cooldown: 0
              groups:
                comunes: { blocks: [coal_ore, IRON_ORE], chance: 0.10, amount: 1 }
                raros: { blocks: [DIAMOND_ORE], chance: 0.50, amount: 2 }
            harvest: { crops: [WHEAT], chance: 0.03, amount: 1, cooldown: 1 }
            mob-kill: { chance: 0.20, amount: 1, cooldown: 3, excluded-spawn-reasons: [spawner, SPAWNER_EGG] }
            distance: { every: 250, max-per-second: 20, chance: 1.0, amount: 1, cooldown: 0 }
            """;

    private YamlConfiguration section = yaml(CONFIG);
    private double dice;
    private long now = 5 * SECOND;
    private JpServiceImpl jp;
    private JpEarningEngine engine;

    private static YamlConfiguration yaml(String text) {
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.loadFromString(text);
        } catch (InvalidConfigurationException e) {
            throw new IllegalArgumentException(e);
        }
        return yaml;
    }

    @BeforeEach
    void setUp() {
        jp = new JpServiceImpl(new JpRepository(), event -> { });
        jp.putLoaded(JpRepository.Row.empty(ANA));
        engine = new JpEarningEngine(jp, () -> section,
                name -> name.equalsIgnoreCase("nope") ? Optional.empty() : RequirementService.upperCase(name),
                () -> dice, () -> now, LOGGER);
        engine.validate();
    }

    @Test
    void leeLasRecompensas() {
        assertEquals(Optional.of(new Reward(0.10, 1)), engine.miningReward("COAL_ORE"));
        assertEquals(Optional.of(new Reward(0.50, 2)), engine.miningReward("DIAMOND_ORE"));
        assertEquals(Optional.empty(), engine.miningReward("STONE"), "Lo que no aparece no da JP");
        assertEquals(Optional.of(new Reward(0.03, 1)), engine.harvestReward("WHEAT"));
        assertEquals(Optional.empty(), engine.harvestReward("COAL_ORE"));
        assertEquals(Optional.of(new Reward(0.20, 1)), engine.mobKillReward(SpawnReason.NATURAL));
        assertEquals(Optional.empty(), engine.mobKillReward(SpawnReason.SPAWNER), "Spawner excluido");
        assertEquals(250, engine.distance().everyBlocks());
    }

    @Test
    void elDadoDecide() {
        Reward coal = engine.miningReward("COAL_ORE").orElseThrow();
        dice = 0.10; // justo en el límite: no gana (gana si el dado sale por debajo de la probabilidad)
        assertEquals(0, engine.tryEarn(ANA, Activity.MINING, coal));
        dice = 0.09;
        assertEquals(1, engine.tryEarn(ANA, Activity.MINING, coal));
        assertEquals(1, jp.getBalance(ANA));
    }

    @Test
    void conMasSaldoEsMasDificil() {
        Reward diamond = engine.miningReward("DIAMOND_ORE").orElseThrow();
        dice = 0.3;
        jp.putLoaded(JpRepository.Row.empty(ANA));
        assertEquals(2, engine.tryEarn(ANA, Activity.MINING, diamond), "0.3 < 0.50 × 1.0");
        jp.add(ANA, 200, "prueba");
        assertEquals(0, engine.tryEarn(ANA, Activity.MINING, diamond), "0.3 ≥ 0.50 × 0.5");
    }

    @Test
    void tramos() {
        List<Tier> tiers = List.of(new Tier(0, 1.0), new Tier(100, 0.5), new Tier(500, 0.25));
        assertEquals(1.0, JpEarningEngine.multiplier(tiers, 0));
        assertEquals(1.0, JpEarningEngine.multiplier(tiers, 99));
        assertEquals(0.5, JpEarningEngine.multiplier(tiers, 100));
        assertEquals(0.25, JpEarningEngine.multiplier(tiers, 10_000));
    }

    @Test
    void enfriamientoPorActividad() {
        Reward mob = engine.mobKillReward(SpawnReason.NATURAL).orElseThrow();
        Reward wheat = engine.harvestReward("WHEAT").orElseThrow();
        dice = 0;
        assertEquals(1, engine.tryEarn(ANA, Activity.MOB_KILL, mob));
        now += 2 * SECOND;
        assertEquals(0, engine.tryEarn(ANA, Activity.MOB_KILL, mob), "3 s de enfriamiento");
        assertEquals(1, engine.tryEarn(ANA, Activity.HARVEST, wheat), "Otra actividad no está en enfriamiento");
        now += SECOND;
        assertEquals(1, engine.tryEarn(ANA, Activity.MOB_KILL, mob), "Ya pasaron 3 s");

        engine.forget(ANA); // al desconectarse
        assertEquals(1, engine.tryEarn(ANA, Activity.MOB_KILL, mob));
    }

    /** JP fijos de un infectado (paso 11.3): sin dado, con el enfriamiento de matar mobs. */
    @Test
    void jpFijosConElMismoEnfriamiento() {
        dice = 0.99; // el dado perdería: aquí no se usa
        assertEquals(2, engine.earnFixed(ANA, Activity.MOB_KILL, 2, "prueba"));
        assertEquals(0, engine.earnFixed(ANA, Activity.MOB_KILL, 2, "prueba"), "En enfriamiento");
        now += 3 * SECOND;
        assertEquals(0, engine.earnFixed(ANA, Activity.MOB_KILL, 0, "prueba"), "Cantidad 0: nada");
        assertEquals(1, engine.earnFixed(ANA, Activity.MOB_KILL, 1, "prueba"));
        assertEquals(3, jp.getBalance(ANA));
        // Por su clave (API para otros módulos): comparte el mismo enfriamiento.
        assertEquals(0, engine.earnFixed(ANA, "mob-kill", 1, "prueba"), "En enfriamiento");
        assertThrows(IllegalArgumentException.class, () -> engine.earnFixed(ANA, "volar", 1, "prueba"));
    }

    @Test
    void perderNoActivaElEnfriamiento() {
        Reward mob = engine.mobKillReward(SpawnReason.NATURAL).orElseThrow();
        dice = 0.99;
        assertEquals(0, engine.tryEarn(ANA, Activity.MOB_KILL, mob));
        dice = 0;
        assertEquals(1, engine.tryEarn(ANA, Activity.MOB_KILL, mob));
    }

    @Test
    void erroresDeConfiguracion() {
        for (String broken : List.of(
                CONFIG.replace("from: 0,", "from: 5,"),                    // sin tramo desde 0
                CONFIG.replace("chance: 0.10", "chance: 1.5"),             // probabilidad mayor que 1
                CONFIG.replace("[coal_ore, IRON_ORE]", "[NOPE]"),          // bloque que no existe
                CONFIG.replace("[DIAMOND_ORE]", "[IRON_ORE]"),             // en dos grupos
                CONFIG.replace("SPAWNER_EGG", "HUEVO"),                    // origen que no existe
                CONFIG.replace("every: 250", "every: 0"),                  // cada 0 bloques
                CONFIG.replace("harvest:", "cosecha:"))) {                 // falta una sección
            section = yaml(broken);
            JpEarningEngine fresh = new JpEarningEngine(jp, () -> section,
                    name -> name.equalsIgnoreCase("nope") ? Optional.empty() : RequirementService.upperCase(name),
                    () -> 0, () -> now, LOGGER);
            assertThrows(IllegalStateException.class, fresh::validate, broken);
        }
    }

    @Test
    void trasRecargarUsaLaNuevaYSiEstaRotaMantieneLaAnterior() {
        section = yaml(CONFIG.replace("chance: 0.10", "chance: 0.40"));
        assertEquals(0.40, engine.miningReward("COAL_ORE").orElseThrow().chance());
        section = yaml(CONFIG.replace("chance: 0.10", "chance: 7"));
        assertEquals(0.40, engine.miningReward("COAL_ORE").orElseThrow().chance(), "Sigue la anterior");
    }

    @Test
    void posicionesDeMineralesColocados() {
        // Cada posición de un chunk da un número distinto, también en alturas negativas.
        assertTrue(AntiExploitService.pack(0, -64, 0) != AntiExploitService.pack(0, -63, 0));
        assertTrue(AntiExploitService.pack(15, 10, 0) != AntiExploitService.pack(0, 10, 15));
        assertEquals(AntiExploitService.pack(3, 70, 4), AntiExploitService.pack(16 + 3, 70, 32 + 4),
                "Solo cuenta la posición dentro del chunk");
    }
}
