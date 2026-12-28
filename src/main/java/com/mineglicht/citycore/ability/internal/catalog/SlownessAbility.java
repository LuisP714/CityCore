package com.mineglicht.citycore.ability.internal.catalog;

import org.bukkit.entity.LivingEntity;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import com.mineglicht.citycore.ability.api.AbilityContext;
import com.mineglicht.citycore.ability.internal.AbilityTools;
import com.mineglicht.citycore.ability.internal.CatalogAbility;
import com.mineglicht.citycore.ability.internal.SettingsReader;

/**
 * Lentitud: ralentiza al objetivo (por ejemplo, a quien acaba de golpear al Gólem).
 * abilities.yml: duration (segundos) y level (1 = Lentitud I).
 */
public class SlownessAbility implements CatalogAbility<SlownessAbility.Settings> {

    public record Settings(int durationTicks, int amplifier) {
    }

    @Override
    public String id() {
        return "lentitud";
    }

    @Override
    public Settings parse(SettingsReader reader) {
        return new Settings(reader.positiveTicks("duration"), reader.positiveInt("level") - 1);
    }

    @Override
    public void execute(AbilityContext context, Settings settings, AbilityTools tools) {
        LivingEntity target = context.target();
        if (target == null || !target.isValid() || !context.enemy(target)) {
            return;
        }
        target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, settings.durationTicks(),
                settings.amplifier()));
    }
}
