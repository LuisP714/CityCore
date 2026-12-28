package com.mineglicht.citycore.ability.internal.catalog;

import java.util.concurrent.ThreadLocalRandom;

import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import com.mineglicht.citycore.ability.api.AbilityContext;
import com.mineglicht.citycore.ability.internal.AbilityTools;
import com.mineglicht.citycore.ability.internal.CatalogAbility;
import com.mineglicht.citycore.ability.internal.SettingsReader;

/**
 * Señuelos: copias quietas de quien la lanza (si es un Gólem, Gólems), con poca vida, y quien
 * la lanza se vuelve invisible unos segundos. Son entidades de habilidad: no sueltan nada y
 * quien las use (el asedio) debe ignorarlas con AbilityService.isAbilityEntity.
 * Si quien la lanza es de un tipo que no se puede crear (un jugador), no hace nada.
 * abilities.yml: count, radius (bloques), health (puntos de vida, 2 = un corazón),
 * duration (segundos), invisibility (segundos; 0 = sin invisibilidad).
 */
public class DecoyAbility implements CatalogAbility<DecoyAbility.Settings> {

    public record Settings(int count, double radius, double health, int durationTicks, long invisibilityTicks) {
    }

    @Override
    public String id() {
        return "senuelos";
    }

    @Override
    public Settings parse(SettingsReader reader) {
        return new Settings(reader.positiveInt("count"), reader.nonNegative("radius"),
                reader.positiveNumber("health"), reader.positiveTicks("duration"), reader.ticks("invisibility"));
    }

    @Override
    public void execute(AbilityContext context, Settings settings, AbilityTools tools) {
        LivingEntity caster = context.caster();
        EntityType type = caster.getType();
        if (!type.isSpawnable() || type.getEntityClass() == null
                || !LivingEntity.class.isAssignableFrom(type.getEntityClass())) {
            return;
        }
        Class<? extends LivingEntity> entityClass = type.getEntityClass().asSubclass(LivingEntity.class);
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (int i = 0; i < settings.count(); i++) {
            double angle = random.nextDouble(Math.PI * 2);
            Location at = caster.getLocation().add(Math.cos(angle) * settings.radius(), 0,
                    Math.sin(angle) * settings.radius());
            if (!at.getBlock().isPassable()) {
                at = caster.getLocation();
            }
            at.setYaw(caster.getLocation().getYaw());
            tools.entities().spawn(at, entityClass, decoy -> {
                decoy.setAI(false); // quieto: solo está para confundir y recibir golpes
                AttributeInstance maxHealth = decoy.getAttribute(Attribute.MAX_HEALTH);
                if (maxHealth != null) {
                    maxHealth.setBaseValue(settings.health());
                }
                decoy.setHealth(Math.min(settings.health(), maxHealth == null ? settings.health() : maxHealth.getValue()));
                decoy.setRemoveWhenFarAway(false);
            }, settings.durationTicks(), context::enemy);
        }
        if (settings.invisibilityTicks() > 0) {
            caster.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY,
                    (int) Math.min(Integer.MAX_VALUE, settings.invisibilityTicks()), 0, false, false, false));
        }
    }
}
