package com.mineglicht.citycore.ability.internal.catalog;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import com.mineglicht.citycore.ability.api.AbilityContext;
import com.mineglicht.citycore.ability.internal.AbilityTools;
import com.mineglicht.citycore.ability.internal.CatalogAbility;
import com.mineglicht.citycore.ability.internal.SettingsReader;

/**
 * Onda sísmica: una onda avanza por el suelo desde quien la lanza hacia el objetivo (o hacia
 * donde mira), un bloque cada "step-every" segundos. A los enemigos que pilla los lanza hacia
 * arriba y los ralentiza; a cada uno, una sola vez. Cada paso busca entidades solo alrededor
 * de ese punto.
 * abilities.yml: length (bloques), width (bloques), step-every (segundos por bloque),
 * lift (fuerza hacia arriba), slowness (segundos), slowness-level (1 = Lentitud I),
 * particle (partícula simple), particles (por paso), height (bloques por encima y por debajo
 * de la onda en los que pilla a alguien).
 */
public class SeismicWaveAbility implements CatalogAbility<SeismicWaveAbility.Settings> {

    public record Settings(int length, double width, int stepTicks, double lift, int slownessTicks,
                           int slownessAmplifier, Particle particle, int particles, double height) {
    }

    @Override
    public String id() {
        return "onda";
    }

    @Override
    public Settings parse(SettingsReader reader) {
        return new Settings(reader.positiveInt("length"), reader.positiveNumber("width"),
                reader.positiveTicks("step-every"), reader.positiveNumber("lift"), reader.positiveTicks("slowness"),
                reader.positiveInt("slowness-level") - 1, reader.particle("particle"), reader.positiveInt("particles"),
                reader.positiveNumber("height"));
    }

    @Override
    public void execute(AbilityContext context, Settings settings, AbilityTools tools) {
        Location origin = context.caster().getLocation();
        World world = origin.getWorld();
        Vector direction = Aim.horizontalDirection(context);
        Set<UUID> hit = new HashSet<>();
        int[] step = {0};
        double half = settings.width() / 2;
        tools.repeat(() -> {
            step[0]++;
            Location point = origin.clone().add(direction.clone().multiply(step[0]));
            world.spawnParticle(settings.particle(), point.clone().add(0, 0.1, 0), settings.particles(),
                    half, 0.05, half, 0);
            for (Entity entity : world.getNearbyEntities(point, half, settings.height(), half)) {
                if (entity instanceof LivingEntity living && context.enemy(living) && hit.add(living.getUniqueId())) {
                    living.setVelocity(living.getVelocity().setY(settings.lift()));
                    living.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, settings.slownessTicks(),
                            settings.slownessAmplifier()));
                }
            }
        }, settings.stepTicks(), (long) settings.length() * settings.stepTicks());
    }
}
