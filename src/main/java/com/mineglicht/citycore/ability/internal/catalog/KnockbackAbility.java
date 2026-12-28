package com.mineglicht.citycore.ability.internal.catalog;

import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.Vector;

import com.mineglicht.citycore.ability.api.AbilityContext;
import com.mineglicht.citycore.ability.internal.AbilityTools;
import com.mineglicht.citycore.ability.internal.CatalogAbility;
import com.mineglicht.citycore.ability.internal.SettingsReader;

/**
 * Empuje en área: aleja a los enemigos cercanos de quien la lanza (y los levanta un poco).
 * Busca entidades una sola vez, al activarse.
 * abilities.yml: radius (bloques), strength (fuerza horizontal), lift (fuerza hacia arriba).
 */
public class KnockbackAbility implements CatalogAbility<KnockbackAbility.Settings> {

    public record Settings(double radius, double strength, double lift) {
    }

    @Override
    public String id() {
        return "empuje";
    }

    @Override
    public Settings parse(SettingsReader reader) {
        return new Settings(reader.positiveNumber("radius"), reader.positiveNumber("strength"),
                reader.nonNegative("lift"));
    }

    @Override
    public void execute(AbilityContext context, Settings settings, AbilityTools tools) {
        LivingEntity caster = context.caster();
        Location center = caster.getLocation();
        double radius = settings.radius();
        for (Entity entity : caster.getNearbyEntities(radius, radius, radius)) {
            if (!(entity instanceof LivingEntity) || !context.enemy(entity)
                    || entity.getLocation().distanceSquared(center) > radius * radius) {
                continue;
            }
            Vector away = entity.getLocation().toVector().subtract(center.toVector()).setY(0);
            if (away.lengthSquared() < 1.0E-4) {
                away = center.getDirection().setY(0); // encima de quien la lanza: hacia donde mira
            }
            if (away.lengthSquared() < 1.0E-4) {
                away = new Vector(1, 0, 0);
            }
            entity.setVelocity(away.normalize().multiply(settings.strength()).setY(settings.lift()));
        }
    }
}
