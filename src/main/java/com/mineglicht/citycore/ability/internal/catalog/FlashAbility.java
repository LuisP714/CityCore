package com.mineglicht.citycore.ability.internal.catalog;

import org.bukkit.Location;
import org.bukkit.Particle;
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
 * Destello: un fogonazo que deja ciegos un momento a los enemigos cercanos que están mirando
 * a quien la lanza (dentro de un cono de "angle" grados) y lo tienen a la vista. Quien está
 * de espaldas no queda ciego. Busca entidades una vez.
 * abilities.yml: radius (bloques), angle (grados), duration (segundos de ceguera),
 * particle (partícula simple del fogonazo), particle-count.
 */
public class FlashAbility implements CatalogAbility<FlashAbility.Settings> {

    public record Settings(double radius, double angle, int durationTicks, Particle particle, int particleCount) {
    }

    @Override
    public String id() {
        return "destello";
    }

    @Override
    public Settings parse(SettingsReader reader) {
        return new Settings(reader.positiveNumber("radius"), reader.angle("angle"), reader.positiveTicks("duration"),
                reader.particle("particle"), reader.positiveInt("particle-count"));
    }

    @Override
    public void execute(AbilityContext context, Settings settings, AbilityTools tools) {
        LivingEntity caster = context.caster();
        Location eye = caster.getEyeLocation();
        caster.getWorld().spawnParticle(settings.particle(), eye, settings.particleCount(), 0.3, 0.3, 0.3, 0.05);
        double radius = settings.radius();
        double maxAngle = Math.toRadians(settings.angle());
        for (Entity entity : caster.getNearbyEntities(radius, radius, radius)) {
            if (!(entity instanceof LivingEntity living) || !context.enemy(living)) {
                continue;
            }
            Location theirEye = living.getEyeLocation();
            if (theirEye.distanceSquared(eye) > radius * radius) {
                continue;
            }
            Vector toCaster = eye.toVector().subtract(theirEye.toVector());
            if (toCaster.lengthSquared() < 1.0E-4 || theirEye.getDirection().angle(toCaster) > maxAngle) {
                continue; // de espaldas o mirando a otro lado
            }
            if (living.hasLineOfSight(caster)) {
                living.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, settings.durationTicks(), 0));
            }
        }
    }
}
