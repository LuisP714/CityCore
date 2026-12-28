package com.mineglicht.citycore.ability.internal.catalog;

import java.util.concurrent.ThreadLocalRandom;

import net.kyori.adventure.util.TriState;

import org.bukkit.Location;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import com.mineglicht.citycore.ability.api.AbilityContext;
import com.mineglicht.citycore.ability.internal.AbilityTools;
import com.mineglicht.citycore.ability.internal.CatalogAbility;
import com.mineglicht.citycore.ability.internal.SettingsReader;

/**
 * Invocación: hace aparecer criaturas temporales alrededor de quien la lanza, que van a por
 * el objetivo. Desaparecen solas, no les hace daño el fuego (ni se ven ardiendo), no sueltan botín ni experiencia, no dan JP (origen CUSTOM)
 * y solo persiguen a los enemigos de quien las invocó (TemporaryEntities).
 * abilities.yml: entity (tipo de criatura), count, radius (bloques), duration (segundos).
 */
public class SummonAbility implements CatalogAbility<SummonAbility.Settings> {

    public record Settings(EntityType entity, int count, double radius, int durationTicks) {
    }

    @Override
    public String id() {
        return "invocacion";
    }

    @Override
    public Settings parse(SettingsReader reader) {
        return new Settings(reader.mobType("entity"), reader.positiveInt("count"), reader.nonNegative("radius"),
                reader.positiveTicks("duration"));
    }

    @Override
    public void execute(AbilityContext context, Settings settings, AbilityTools tools) {
        LivingEntity caster = context.caster();
        LivingEntity target = context.enemy(context.target()) ? context.target() : null;
        Class<? extends Mob> type = settings.entity().getEntityClass().asSubclass(Mob.class);
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (int i = 0; i < settings.count(); i++) {
            double angle = random.nextDouble(Math.PI * 2);
            Location at = caster.getLocation().add(Math.cos(angle) * settings.radius(), 0,
                    Math.sin(angle) * settings.radius());
            if (!at.getBlock().isPassable() || !at.clone().add(0, 1, 0).getBlock().isPassable()) {
                at = caster.getLocation(); // dentro de un bloque: aparece junto a quien la lanza
            }
            tools.entities().spawn(at, type, mob -> {
                // Ni arden ni se ven ardiendo (sol, lava, fuego): no depende de cómo prenda el fuego.
                mob.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, settings.durationTicks(), 0,
                        false, false, false));
                mob.setVisualFire(TriState.FALSE);
                mob.setRemoveWhenFarAway(false); // la quita la habilidad al terminar, no el despawn
                if (target != null) {
                    mob.setTarget(target);
                }
            }, settings.durationTicks(), context::enemy);
        }
    }
}
