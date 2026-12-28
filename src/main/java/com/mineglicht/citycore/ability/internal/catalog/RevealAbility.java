package com.mineglicht.citycore.ability.internal.catalog;

import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import com.mineglicht.citycore.ability.api.AbilityContext;
import com.mineglicht.citycore.ability.internal.AbilityTools;
import com.mineglicht.citycore.ability.internal.CatalogAbility;
import com.mineglicht.citycore.ability.internal.SettingsReader;

/**
 * Revelar: los enemigos cercanos brillan a través de las paredes (efecto Brillo de vanilla:
 * lo ven todos los jugadores). Busca entidades una vez.
 * abilities.yml: radius (bloques), duration (segundos).
 */
public class RevealAbility implements CatalogAbility<RevealAbility.Settings> {

    public record Settings(double radius, int durationTicks) {
    }

    @Override
    public String id() {
        return "revelar";
    }

    @Override
    public Settings parse(SettingsReader reader) {
        return new Settings(reader.positiveNumber("radius"), reader.positiveTicks("duration"));
    }

    @Override
    public void execute(AbilityContext context, Settings settings, AbilityTools tools) {
        LivingEntity caster = context.caster();
        double radius = settings.radius();
        for (Entity entity : caster.getNearbyEntities(radius, radius, radius)) {
            if (entity instanceof LivingEntity living && context.enemy(living)
                    && living.getLocation().distanceSquared(caster.getLocation()) <= radius * radius) {
                living.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, settings.durationTicks(), 0,
                        false, false, false));
            }
        }
    }
}
