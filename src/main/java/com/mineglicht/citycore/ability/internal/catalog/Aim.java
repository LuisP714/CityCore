package com.mineglicht.citycore.ability.internal.catalog;

import java.util.Optional;

import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.Vector;

import com.mineglicht.citycore.ability.api.AbilityContext;

/** Cálculos de dirección y búsqueda comunes a varias habilidades del catálogo. */
final class Aim {

    private Aim() {
    }

    /** Dirección horizontal (largo 1) hacia el objetivo, o hacia donde mira quien la lanza si no hay. */
    static Vector horizontalDirection(AbilityContext context) {
        LivingEntity caster = context.caster();
        Location from = caster.getLocation();
        Vector direction = null;
        if (context.target() != null && context.target().getWorld().equals(caster.getWorld())) {
            direction = context.target().getLocation().toVector().subtract(from.toVector()).setY(0);
        }
        if (direction == null || direction.lengthSquared() < 1.0E-4) {
            direction = from.getDirection().setY(0);
        }
        if (direction.lengthSquared() < 1.0E-4) {
            direction = new Vector(1, 0, 0); // mirando recto arriba o abajo
        }
        return direction.normalize();
    }

    /**
     * El objetivo si es enemigo, está a menos de "range" y a la vista; si no, el enemigo vivo
     * más cercano que cumpla lo mismo (una sola búsqueda).
     */
    static Optional<LivingEntity> enemyInSight(AbilityContext context, double range) {
        LivingEntity caster = context.caster();
        double max = range * range;
        LivingEntity target = context.target();
        if (target != null && target.isValid() && context.enemy(target)
                && target.getWorld().equals(caster.getWorld())
                && target.getLocation().distanceSquared(caster.getLocation()) <= max
                && caster.hasLineOfSight(target)) {
            return Optional.of(target);
        }
        LivingEntity best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Entity entity : caster.getNearbyEntities(range, range, range)) {
            if (!(entity instanceof LivingEntity living) || !context.enemy(living)) {
                continue;
            }
            double distance = living.getLocation().distanceSquared(caster.getLocation());
            if (distance <= max && distance < bestDistance && caster.hasLineOfSight(living)) {
                best = living;
                bestDistance = distance;
            }
        }
        return Optional.ofNullable(best);
    }
}
