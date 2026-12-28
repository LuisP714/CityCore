package com.mineglicht.citycore.ability.internal.catalog;

import java.util.Optional;

import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.Vector;

import com.mineglicht.citycore.ability.api.AbilityContext;
import com.mineglicht.citycore.ability.internal.AbilityTools;
import com.mineglicht.citycore.ability.internal.CatalogAbility;
import com.mineglicht.citycore.ability.internal.SettingsReader;

/**
 * Torreta: un dispensador decorativo (BlockDisplay: sin cuerpo, no se puede golpear) aparece
 * junto a quien la lanza y, cada "fire-every" segundos, dispara una flecha al enemigo vivo más
 * cercano que tenga a la vista. Las flechas son de quien la lanzó (el daño es suyo), no se
 * pueden recoger y desaparecen al terminar la torreta.
 * abilities.yml: duration (segundos), distance (bloques al lado de quien la lanza),
 * range (bloques), fire-every (segundos), arrow-speed (bloques por tick), damage (daño base de la flecha).
 */
public class TurretAbility implements CatalogAbility<TurretAbility.Settings> {

    public record Settings(int durationTicks, double distance, double range, int fireTicks, double arrowSpeed,
                           double damage) {
    }

    @Override
    public String id() {
        return "torreta";
    }

    @Override
    public Settings parse(SettingsReader reader) {
        return new Settings(reader.positiveTicks("duration"), reader.nonNegative("distance"),
                reader.positiveNumber("range"), reader.positiveTicks("fire-every"),
                reader.positiveNumber("arrow-speed"), reader.nonNegative("damage"));
    }

    @Override
    public void execute(AbilityContext context, Settings settings, AbilityTools tools) {
        LivingEntity caster = context.caster();
        Vector direction = Aim.horizontalDirection(context);
        Vector side = new Vector(-direction.getZ(), 0, direction.getX());
        Location spot = caster.getLocation().add(side.multiply(settings.distance()));
        // El display se dibuja desde la esquina del bloque: se pone en la esquina para que ocupe un bloque justo.
        Location corner = spot.getBlock().getLocation();
        if (!corner.getBlock().isPassable()) {
            corner = caster.getLocation().getBlock().getLocation();
        }
        BlockDisplay turret = tools.entities().spawn(corner, BlockDisplay.class,
                display -> display.setBlock(Material.DISPENSER.createBlockData()),
                settings.durationTicks(), context::enemy);
        Location muzzle = corner.clone().add(0.5, 0.5, 0.5);
        tools.repeat(() -> {
            if (!turret.isValid()) {
                return;
            }
            nearestVisibleEnemy(context, muzzle, settings.range())
                    .ifPresent(target -> shoot(context, tools, muzzle, target, settings));
        }, settings.fireTicks(), settings.durationTicks());
    }

    private static Optional<LivingEntity> nearestVisibleEnemy(AbilityContext context, Location muzzle, double range) {
        World world = muzzle.getWorld();
        LivingEntity best = null;
        double bestDistance = range * range;
        for (Entity entity : world.getNearbyEntities(muzzle, range, range, range)) {
            if (!(entity instanceof LivingEntity living) || !context.enemy(living) || living.isDead()) {
                continue;
            }
            Location aim = aimPoint(living);
            double distance = aim.distanceSquared(muzzle);
            if (distance > bestDistance || distance < 1.0E-4) {
                continue;
            }
            Vector toTarget = aim.toVector().subtract(muzzle.toVector());
            // A la vista: ningún bloque sólido entre la boca de la torreta y el objetivo.
            if (world.rayTraceBlocks(muzzle, toTarget, Math.sqrt(distance), FluidCollisionMode.NEVER, true) == null) {
                best = living;
                bestDistance = distance;
            }
        }
        return Optional.ofNullable(best);
    }

    private static Location aimPoint(LivingEntity target) {
        return target.getLocation().add(0, target.getHeight() / 2, 0);
    }

    private static void shoot(AbilityContext context, AbilityTools tools, Location muzzle, LivingEntity target,
                              Settings settings) {
        Vector direction = aimPoint(target).toVector().subtract(muzzle.toVector()).normalize();
        // Sale un poco por delante para no chocar con el propio dispensador.
        Location from = muzzle.clone().add(direction.clone().multiply(0.8));
        tools.entities().spawn(from, Arrow.class, arrow -> {
            arrow.setShooter(context.caster());
            arrow.setVelocity(direction.clone().multiply(settings.arrowSpeed()));
            arrow.setDamage(settings.damage());
            arrow.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);
        }, settings.durationTicks(), context::enemy);
    }
}
