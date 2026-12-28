package com.mineglicht.citycore.ability.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
import org.bukkit.entity.EntityType;
import org.junit.jupiter.api.Test;

import com.mineglicht.citycore.ability.internal.catalog.DecoyAbility;
import com.mineglicht.citycore.ability.internal.catalog.DeflectAbility;
import com.mineglicht.citycore.ability.internal.catalog.FireZoneAbility;
import com.mineglicht.citycore.ability.internal.catalog.FlashAbility;
import com.mineglicht.citycore.ability.internal.catalog.HealAbility;
import com.mineglicht.citycore.ability.internal.catalog.KnockbackAbility;
import com.mineglicht.citycore.ability.internal.catalog.PullAbility;
import com.mineglicht.citycore.ability.internal.catalog.RevealAbility;
import com.mineglicht.citycore.ability.internal.catalog.SeismicWaveAbility;
import com.mineglicht.citycore.ability.internal.catalog.SlownessAbility;
import com.mineglicht.citycore.ability.internal.catalog.SmokeAbility;
import com.mineglicht.citycore.ability.internal.catalog.SummonAbility;
import com.mineglicht.citycore.ability.internal.catalog.TurretAbility;

/** Lectura y comprobación de los valores propios de cada habilidad de la primera tanda. */
class CatalogAbilitiesTest {

    private static SettingsReader reader(String text) throws InvalidConfigurationException {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString(text);
        return new SettingsReader(yaml, "abilities.prueba");
    }

    private static void assertKeyError(String key, Runnable parse) {
        IllegalStateException error = assertThrows(IllegalStateException.class, parse::run);
        assertTrue(error.getMessage().contains("abilities.prueba." + key), error.getMessage());
    }

    @Test
    void empuje() throws Exception {
        assertEquals(new KnockbackAbility.Settings(5, 1.5, 0),
                new KnockbackAbility().parse(reader("radius: 5\nstrength: 1.5\nlift: 0")));
        SettingsReader zero = reader("radius: 0\nstrength: 1\nlift: 0");
        assertKeyError("radius", () -> new KnockbackAbility().parse(zero));
    }

    @Test
    void humo() throws Exception {
        String valid = "radius: 5\nduration: 6\nblindness: 2\ncheck-every: 0.5\n"
                + "particle: campfire_cosy_smoke\npuffs: 40\npuff-particles: 6\npuff-spread: 0.6";
        assertEquals(new SmokeAbility.Settings(5, 120, 40, 10, Particle.CAMPFIRE_COSY_SMOKE, 40, 6, 0.6),
                new SmokeAbility().parse(reader(valid)));
        SettingsReader zero = reader(valid.replace("duration: 6", "duration: 0"));
        assertKeyError("duration", () -> new SmokeAbility().parse(zero));
        SettingsReader noCheck = reader(valid.replace("check-every: 0.5", "check-every: 0"));
        assertKeyError("check-every", () -> new SmokeAbility().parse(noCheck));
    }

    // El Muro no se prueba aquí: comprobar que el bloque es sólido (Material.isBlock) necesita
    // el servidor real. Se prueba en el servidor (un error en "block" se ve al arrancar o con /cc reload).

    @Test
    void invocacion() throws Exception {
        assertEquals(new SummonAbility.Settings(EntityType.ZOMBIE, 2, 2, 300),
                new SummonAbility().parse(reader("entity: zombie\ncount: 2\nradius: 2\nduration: 15")));
        // Un soporte de armadura no es una criatura con IA.
        SettingsReader stand = reader("entity: ARMOR_STAND\ncount: 2\nradius: 2\nduration: 15");
        assertKeyError("entity", () -> new SummonAbility().parse(stand));
    }

    @Test
    void desviar() throws Exception {
        assertEquals(new DeflectAbility.Settings(80, 1),
                new DeflectAbility().parse(reader("duration: 4\nspeed-multiplier: 1")));
        SettingsReader none = reader("duration: 4\nspeed-multiplier: 0");
        assertKeyError("speed-multiplier", () -> new DeflectAbility().parse(none));
    }

    @Test
    void senuelos() throws Exception {
        assertEquals(new DecoyAbility.Settings(2, 2, 10, 200, 60), new DecoyAbility().parse(reader(
                "count: 2\nradius: 2\nhealth: 10\nduration: 10\ninvisibility: 3")));
        SettingsReader noHealth = reader("count: 2\nradius: 2\nhealth: 0\nduration: 10\ninvisibility: 0");
        assertKeyError("health", () -> new DecoyAbility().parse(noHealth));
    }

    @Test
    void destello() throws Exception {
        String valid = "radius: 10\nangle: 60\nduration: 2\nparticle: end_rod\nparticle-count: 40";
        assertEquals(new FlashAbility.Settings(10, 60, 40, Particle.END_ROD, 40),
                new FlashAbility().parse(reader(valid)));
        SettingsReader wide = reader(valid.replace("angle: 60", "angle: 200"));
        assertKeyError("angle", () -> new FlashAbility().parse(wide));
    }

    @Test
    void onda() throws Exception {
        String valid = "length: 12\nwidth: 3\nstep-every: 0.1\nlift: 0.8\nslowness: 3\nslowness-level: 2\n"
                + "height: 1.5\nparticle: cloud\nparticles: 12";
        assertEquals(new SeismicWaveAbility.Settings(12, 3, 2, 0.8, 60, 1, Particle.CLOUD, 12, 1.5),
                new SeismicWaveAbility().parse(reader(valid)));
        SettingsReader noLevel = reader(valid.replace("slowness-level: 2", "slowness-level: 0"));
        assertKeyError("slowness-level", () -> new SeismicWaveAbility().parse(noLevel));
    }

    @Test
    void revelar() throws Exception {
        assertEquals(new RevealAbility.Settings(20, 160), new RevealAbility().parse(reader("radius: 20\nduration: 8")));
    }

    @Test
    void fuego() throws Exception {
        String valid = "length: 10\nwidth: 2\nduration: 6\ncheck-every: 0.5\nfire: 3\nheight: 1.5\n"
                + "particle: flame\npuffs: 30\npuff-particles: 3\npuff-spread: 0.2";
        assertEquals(new FireZoneAbility.Settings(10, 2, 120, 10, 60, Particle.FLAME, 30, 3, 0.2, 1.5),
                new FireZoneAbility().parse(reader(valid)));
        SettingsReader noFire = reader(valid.replace("fire: 3", "fire: 0"));
        assertKeyError("fire", () -> new FireZoneAbility().parse(noFire));
    }

    @Test
    void curacion() throws Exception {
        String valid = "radius: 12\namount: 20\ninclude-caster: true\nparticle: heart\nparticle-count: 6";
        assertEquals(new HealAbility.Settings(12, 20, true, Particle.HEART, 6),
                new HealAbility().parse(reader(valid)));
        SettingsReader notBool = reader(valid.replace("include-caster: true", "include-caster: si"));
        assertKeyError("include-caster", () -> new HealAbility().parse(notBool));
    }

    @Test
    void torreta() throws Exception {
        assertEquals(new TurretAbility.Settings(200, 2, 16, 20, 2, 2), new TurretAbility().parse(reader(
                "duration: 10\ndistance: 2\nrange: 16\nfire-every: 1\narrow-speed: 2\ndamage: 2")));
        SettingsReader noRange = reader("duration: 10\ndistance: 2\nrange: 0\nfire-every: 1\narrow-speed: 2\ndamage: 2");
        assertKeyError("range", () -> new TurretAbility().parse(noRange));
    }

    @Test
    void atraccion() throws Exception {
        assertEquals(new PullAbility.Settings(15, 0.12, 0.6),
                new PullAbility().parse(reader("range: 15\nstrength: 0.12\nlift: 0.6")));
    }

    /** El abilities.yml del plugin es válido para todas las habilidades (salvo el Muro: necesita el servidor). */
    @Test
    void elAbilitiesYmlDelPluginEsValidoParaTodas() throws Exception {
        AbilityCatalog catalog = new AbilityCatalog(List.of(new SlownessAbility(), new KnockbackAbility(),
                new SmokeAbility(), new SummonAbility(), new DeflectAbility(), new DecoyAbility(), new FlashAbility(),
                new SeismicWaveAbility(), new RevealAbility(), new FireZoneAbility(), new HealAbility(),
                new TurretAbility(), new PullAbility()), Logger.getLogger("test"));
        try (InputStream in = getClass().getClassLoader().getResourceAsStream("abilities.yml")) {
            YamlConfiguration yaml = new YamlConfiguration();
            yaml.load(new InputStreamReader(in, StandardCharsets.UTF_8));
            catalog.load(yaml);
        }
        assertEquals(13, catalog.ids().size());
    }
}
