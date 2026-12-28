package com.mineglicht.citycore.ability.internal.catalog;

import java.util.concurrent.ThreadLocalRandom;

import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import com.mineglicht.citycore.ability.api.AbilityContext;
import com.mineglicht.citycore.ability.internal.AbilityTools;
import com.mineglicht.citycore.ability.internal.CatalogAbility;
import com.mineglicht.citycore.ability.internal.SettingsReader;

/**
 * Zona de fuego: línea de llamas en el suelo desde quien la lanza hacia el objetivo (o hacia
 * donde mira). Son partículas, no bloques de fuego: el fuego de verdad se propaga y quema
 * casas (doFireTick no se puede impedir bloque a bloque). Cada "check-every" segundos pone
 * llamas y prende a los enemigos que estén sobre la línea (una búsqueda por revisión).
 * abilities.yml: length, width (bloques), duration (segundos), check-every (segundos),
 * fire (segundos ardiendo), particle (partícula simple), puffs (bocanadas por revisión),
 * puff-particles, puff-spread (como en Humo), height (bloques por encima y por debajo de la
 * línea en los que alcanza a alguien).
 */
public class FireZoneAbility implements CatalogAbility<FireZoneAbility.Settings> {

    public record Settings(int length, double width, int durationTicks, int checkTicks, int fireTicks,
                           Particle particle, int puffs, int puffParticles, double puffSpread,
                           double height) {
    }

    @Override
    public String id() {
        return "fuego";
    }

    @Override
    public Settings parse(SettingsReader reader) {
        return new Settings(reader.positiveInt("length"), reader.positiveNumber("width"),
                reader.positiveTicks("duration"), reader.positiveTicks("check-every"), reader.positiveTicks("fire"),
                reader.particle("particle"), reader.positiveInt("puffs"),
                reader.positiveInt("puff-particles"), reader.nonNegative("puff-spread"), reader.positiveNumber("height"));
    }

    @Override
    public void execute(AbilityContext context, Settings settings, AbilityTools tools) {
        Location start = context.caster().getLocation();
        World world = start.getWorld();
        Vector direction = Aim.horizontalDirection(context);
        Vector side = new Vector(-direction.getZ(), 0, direction.getX());
        Location end = start.clone().add(direction.clone().multiply(settings.length()));
        double half = settings.width() / 2;
        BoundingBox area = BoundingBox.of(start, end).expand(half, settings.height(), half);
        tools.repeat(() -> {
            ThreadLocalRandom random = ThreadLocalRandom.current();
            for (int i = 0; i < settings.puffs(); i++) {
                Location at = start.clone()
                        .add(direction.clone().multiply(random.nextDouble() * settings.length()))
                        .add(side.clone().multiply((random.nextDouble() * 2 - 1) * half))
                        .add(0, 0.1, 0);
                world.spawnParticle(settings.particle(), at, settings.puffParticles(), settings.puffSpread(), 0.05,
                        settings.puffSpread(), 0);
            }
            for (Entity entity : world.getNearbyEntities(area)) {
                if (entity instanceof LivingEntity living && context.enemy(living)
                        && onLine(living.getLocation(), start, direction, settings.length(), half, settings.height())) {
                    living.setFireTicks(Math.max(living.getFireTicks(), settings.fireTicks()));
                }
            }
        }, settings.checkTicks(), settings.durationTicks());
    }

    /** true si el punto está sobre la línea (a lo largo, entre 0 y length; a lo ancho, a menos de half). */
    static boolean onLine(Location point, Location start, Vector direction, double length, double half,
                          double height) {
        if (Math.abs(point.getY() - start.getY()) > height) {
            return false;
        }
        Vector offset = point.toVector().subtract(start.toVector()).setY(0);
        double along = offset.dot(direction);
        if (along < 0 || along > length) {
            return false;
        }
        double across = offset.subtract(direction.clone().multiply(along)).length();
        return across <= half;
    }
}
