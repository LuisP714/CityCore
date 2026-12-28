package com.mineglicht.citycore.ability.internal.catalog;

import org.bukkit.entity.LivingEntity;
import org.bukkit.util.Vector;

import com.mineglicht.citycore.ability.api.AbilityContext;
import com.mineglicht.citycore.ability.internal.AbilityTools;
import com.mineglicht.citycore.ability.internal.CatalogAbility;
import com.mineglicht.citycore.ability.internal.SettingsReader;

/**
 * Atracción: tira del objetivo (o del enemigo más cercano a la vista) hacia quien la lanza.
 * La fuerza crece con la distancia, para que caiga cerca venga de donde venga.
 * abilities.yml: range (bloques), strength (fuerza por bloque de distancia), lift (hacia arriba).
 */
public class PullAbility implements CatalogAbility<PullAbility.Settings> {

    public record Settings(double range, double strength, double lift) {
    }

    @Override
    public String id() {
        return "atraccion";
    }

    @Override
    public Settings parse(SettingsReader reader) {
        return new Settings(reader.positiveNumber("range"), reader.positiveNumber("strength"),
                reader.nonNegative("lift"));
    }

    @Override
    public void execute(AbilityContext context, Settings settings, AbilityTools tools) {
        Aim.enemyInSight(context, settings.range()).ifPresent(target -> pull(context.caster(), target, settings));
    }

    private static void pull(LivingEntity caster, LivingEntity target, Settings settings) {
        Vector toCaster = caster.getLocation().toVector().subtract(target.getLocation().toVector()).setY(0);
        double distance = toCaster.length();
        if (distance < 1.0E-2) {
            return;
        }
        target.setVelocity(toCaster.multiply(settings.strength()).setY(settings.lift()));
    }
}
