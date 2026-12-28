package com.mineglicht.citycore.ability.internal.catalog;

import java.util.concurrent.ThreadLocalRandom;

import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import com.mineglicht.citycore.ability.api.AbilityContext;
import com.mineglicht.citycore.ability.internal.AbilityTools;
import com.mineglicht.citycore.ability.internal.CatalogAbility;
import com.mineglicht.citycore.ability.internal.SettingsReader;

/**
 * Humo: semiesfera de humo alrededor de quien la lanza (tan alta como su radio) que deja
 * ciegos a los enemigos que están dentro. Se queda donde se lanzó.
 *
 * No usa la nube de vanilla (es plana, medio bloque de alto). Cada "check-every" segundos:
 * pone partículas en puntos al azar de la semiesfera y busca una vez a quién hay dentro.
 * abilities.yml: radius (bloques, también la altura), duration (segundos que dura),
 * blindness (segundos de ceguera; se renueva en cada revisión), check-every (segundos entre
 * revisiones), particle (partícula simple), puffs (bocanadas por revisión), puff-particles
 * (partículas por bocanada) y puff-spread (bloques que se reparten alrededor de cada bocanada).
 */
public class SmokeAbility implements CatalogAbility<SmokeAbility.Settings> {

    public record Settings(double radius, int durationTicks, int blindnessTicks, int checkTicks,
                           Particle particle, int puffs,
                           int puffParticles, double puffSpread) {
    }

    @Override
    public String id() {
        return "humo";
    }

    @Override
    public Settings parse(SettingsReader reader) {
        return new Settings(reader.positiveNumber("radius"), reader.positiveTicks("duration"),
                reader.positiveTicks("blindness"), reader.positiveTicks("check-every"),
                reader.particle("particle"), reader.positiveInt("puffs"),
                reader.positiveInt("puff-particles"), reader.nonNegative("puff-spread"));
    }

    @Override
    public void execute(AbilityContext context, Settings settings, AbilityTools tools) {
        Location center = context.caster().getLocation();
        World world = center.getWorld();
        double radius = settings.radius();
        tools.repeat(() -> {
            spawnParticles(world, center, settings);
            for (Entity entity : world.getNearbyEntities(center, radius, radius, radius)) {
                if (entity instanceof LivingEntity living && context.enemy(living) && inside(living, center, radius)) {
                    living.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, settings.blindnessTicks(), 0));
                }
            }
        }, settings.checkTicks(), settings.durationTicks());
    }

    /** Dentro de la semiesfera: por encima del suelo donde se lanzó y a menos del radio (pies u ojos). */
    static boolean inside(LivingEntity entity, Location center, double radius) {
        Location feet = entity.getLocation();
        if (feet.getY() < center.getY() - 1) {
            return false;
        }
        double max = radius * radius;
        return feet.distanceSquared(center) <= max || entity.getEyeLocation().distanceSquared(center) <= max;
    }

    /**
     * Bocanadas de partículas en puntos al azar de la semiesfera, con el mismo número en cada altura.
     * (Repartidas por igual en el volumen, casi todas quedarían abajo: la mitad del volumen
     * está por debajo de un tercio de la altura, y la cúpula parecería mucho más baja.)
     */
    private static void spawnParticles(World world, Location center, Settings settings) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        double radius = settings.radius();
        for (int i = 0; i < settings.puffs(); i++) {
            double height = random.nextDouble() * radius;
            // Radio del círculo de la semiesfera a esa altura; raíz cuadrada para repartir por igual en el círculo.
            double ring = Math.sqrt(radius * radius - height * height) * Math.sqrt(random.nextDouble());
            double theta = random.nextDouble(Math.PI * 2);
            double x = center.getX() + ring * Math.cos(theta);
            double y = center.getY() + height;
            double z = center.getZ() + ring * Math.sin(theta);
            // Una bocanada: varias partículas repartidas alrededor del punto (lo calcula el juego del
            // jugador: un solo paquete). Velocidad 0: se quedan casi quietas.
            double spread = settings.puffSpread();
            world.spawnParticle(settings.particle(), x, y, z, settings.puffParticles(), spread, spread, spread, 0);
        }
    }
}
