package com.mineglicht.citycore.jp.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import java.util.logging.Logger;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import com.mineglicht.citycore.jp.internal.RequirementService.Check;
import com.mineglicht.citycore.jp.internal.RequirementService.Rule;

class RequirementServiceTest {

    private static final Logger LOGGER = Logger.getLogger("RequirementServiceTest");

    private YamlConfiguration section = yaml("""
            hierro: { blocks: [iron_ore, DEEPSLATE_IRON_ORE], require: 10, cost: 1 }
            diamante: { blocks: [DIAMOND_ORE], require: 50, cost: 5 }
            """);

    private YamlConfiguration items = yaml("""
            diamante: { items: [diamond_pickaxe, DIAMOND_HELMET], require: 50, craft-cost: 8 }
            tridente: { items: [TRIDENT], require: 40, craft-cost: 0 }
            """);

    private static YamlConfiguration yaml(String text) {
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.loadFromString(text);
        } catch (InvalidConfigurationException e) {
            throw new IllegalArgumentException(e);
        }
        return yaml;
    }

    /** Sin servidor: cualquier nombre es un bloque válido salvo "NOPE". */
    private RequirementService service() {
        return new RequirementService(() -> section, () -> items, RequirementServiceTest::name,
                RequirementServiceTest::name, LOGGER);
    }

    private static Optional<String> name(String name) {
        return name.equalsIgnoreCase("nope") ? Optional.empty() : RequirementService.upperCase(name);
    }

    @Test
    void leeLosGruposYNormalizaLosNombres() {
        RequirementService service = service();
        service.validate();
        assertEquals(Optional.of(new Rule(10, 1)), service.miningRule("IRON_ORE"));
        assertEquals(Optional.of(new Rule(10, 1)), service.miningRule("DEEPSLATE_IRON_ORE"));
        assertEquals(Optional.of(new Rule(50, 5)), service.miningRule("DIAMOND_ORE"));
        assertEquals(Optional.empty(), service.miningRule("COAL_ORE"), "Lo que no aparece es libre");
    }

    @Test
    void leeLosObjetosConSuCosteDeFabricacion() {
        RequirementService service = service();
        service.validate();
        assertEquals(Optional.of(new Rule(50, 8)), service.itemRule("DIAMOND_PICKAXE"));
        assertEquals(Optional.of(new Rule(50, 8)), service.itemRule("DIAMOND_HELMET"));
        assertEquals(Optional.of(new Rule(40, 0)), service.itemRule("TRIDENT"));
        assertEquals(Optional.empty(), service.itemRule("STONE_PICKAXE"), "Lo que no aparece es libre");
        assertEquals(Optional.empty(), service.miningRule("DIAMOND_PICKAXE"), "Las tablas no se mezclan");
    }

    @Test
    void erroresEnObjetos() {
        items = yaml("malo: { items: [NOPE], require: 1, craft-cost: 1 }");
        assertThrows(IllegalStateException.class, service()::validate, "Objeto que no existe");

        items = yaml("malo: { items: [IRON_SWORD], require: 1, cost: 1 }");
        assertThrows(IllegalStateException.class, service()::validate, "Falta craft-cost");

        items = yaml("""
                a: { items: [IRON_SWORD], require: 1, craft-cost: 1 }
                b: { items: [IRON_SWORD], require: 2, craft-cost: 1 }
                """);
        assertThrows(IllegalStateException.class, service()::validate, "En dos grupos");
    }

    @Test
    void variasUnidades() {
        Rule diamond = new Rule(50, 8);
        assertEquals(Check.OK, RequirementService.check(64, diamond, 8), "8 × 8 = 64");
        assertEquals(Check.CANNOT_AFFORD, RequirementService.check(63, diamond, 8));
        assertEquals(Check.BELOW_REQUIREMENT, RequirementService.check(49, diamond, 1));
        assertEquals(Long.MAX_VALUE, RequirementService.totalCost(new Rule(0, Long.MAX_VALUE), 2), "Sin desbordar");
    }

    @Test
    void comprobacion() {
        Rule diamond = new Rule(50, 5);
        assertEquals(Check.OK, RequirementService.check(50, diamond));
        assertEquals(Check.BELOW_REQUIREMENT, RequirementService.check(49, diamond));
        // Requisito bajo y coste alto: llega al requisito pero no puede pagar.
        assertEquals(Check.CANNOT_AFFORD, RequirementService.check(3, new Rule(0, 5)));
        assertEquals(Check.OK, RequirementService.check(0, new Rule(0, 0)));
    }

    @Test
    void erroresDeConfiguracion() {
        section = yaml("malo: { blocks: [NOPE], require: 1, cost: 1 }");
        assertThrows(IllegalStateException.class, service()::validate, "Bloque que no existe");

        section = yaml("malo: { blocks: [IRON_ORE], require: -1, cost: 1 }");
        assertThrows(IllegalStateException.class, service()::validate, "Negativo");

        section = yaml("malo: { blocks: [IRON_ORE], require: 1.5, cost: 1 }");
        assertThrows(IllegalStateException.class, service()::validate, "Decimal");

        section = yaml("malo: { blocks: [], require: 1, cost: 1 }");
        assertThrows(IllegalStateException.class, service()::validate, "Sin bloques");

        section = yaml("""
                a: { blocks: [IRON_ORE], require: 1, cost: 1 }
                b: { blocks: [iron_ore], require: 2, cost: 1 }
                """);
        IllegalStateException e = assertThrows(IllegalStateException.class, service()::validate);
        assertTrue(e.getMessage().contains("más de un grupo"), e.getMessage());
    }

    @Test
    void trasRecargarUsaLaNuevaYSiEstaRotaMantieneLaAnterior() {
        RequirementService service = service();
        service.validate();

        section = yaml("hierro: { blocks: [IRON_ORE], require: 99, cost: 9 }"); // /cc reload
        assertEquals(Optional.of(new Rule(99, 9)), service.miningRule("IRON_ORE"));

        section = yaml("hierro: { blocks: [NOPE], require: 1, cost: 1 }"); // recarga con un error
        assertEquals(Optional.of(new Rule(99, 9)), service.miningRule("IRON_ORE"), "Sigue la anterior");
    }
}
