package com.mineglicht.citycore.ability.internal.catalog;

import org.bukkit.Particle;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;

import com.mineglicht.citycore.ability.api.AbilityContext;
import com.mineglicht.citycore.ability.internal.AbilityTools;
import com.mineglicht.citycore.ability.internal.CatalogAbility;
import com.mineglicht.citycore.ability.internal.SettingsReader;

/**
 * Curación: cura a los aliados cercanos (la regla de aliados la da quien la dispara: para el
 * Gólem, los Gólems de su ciudad). Sin regla de aliados, solo puede curar a quien la lanza.
 * Busca entidades una vez.
 * abilities.yml: radius (bloques), amount (puntos de vida, 2 = un corazón),
 * include-caster (true/false), particle (partícula simple sobre cada curado), particle-count.
 */
public class HealAbility implements CatalogAbility<HealAbility.Settings> {

    public record Settings(double radius, double amount, boolean includeCaster, Particle particle,
                           int particleCount) {
    }

    @Override
    public String id() {
        return "curacion";
    }

    @Override
    public Settings parse(SettingsReader reader) {
        return new Settings(reader.positiveNumber("radius"), reader.positiveNumber("amount"),
                reader.bool("include-caster"), reader.particle("particle"), reader.positiveInt("particle-count"));
    }

    @Override
    public void execute(AbilityContext context, Settings settings, AbilityTools tools) {
        LivingEntity caster = context.caster();
        if (settings.includeCaster()) {
            heal(caster, settings);
        }
        double radius = settings.radius();
        for (Entity entity : caster.getNearbyEntities(radius, radius, radius)) {
            if (entity instanceof LivingEntity living && context.ally(living)
                    && living.getLocation().distanceSquared(caster.getLocation()) <= radius * radius) {
                heal(living, settings);
            }
        }
    }

    private static void heal(LivingEntity entity, Settings settings) {
        AttributeInstance maxHealth = entity.getAttribute(Attribute.MAX_HEALTH);
        if (maxHealth == null || entity.isDead()) {
            return;
        }
        entity.setHealth(Math.min(maxHealth.getValue(), entity.getHealth() + settings.amount()));
        entity.getWorld().spawnParticle(settings.particle(), entity.getEyeLocation().add(0, 0.5, 0),
                settings.particleCount(), 0.4, 0.3, 0.4, 0);
    }
}
