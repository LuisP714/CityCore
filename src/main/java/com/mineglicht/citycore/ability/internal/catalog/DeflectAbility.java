package com.mineglicht.citycore.ability.internal.catalog;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.bukkit.entity.Entity;
import org.bukkit.entity.Fireball;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.ProjectileHitEvent;

import com.mineglicht.citycore.ability.api.AbilityContext;
import com.mineglicht.citycore.ability.internal.AbilityTools;
import com.mineglicht.citycore.ability.internal.CatalogAbility;
import com.mineglicht.citycore.ability.internal.SettingsReader;

/**
 * Desviar proyectiles: escudo de unos segundos. Las flechas, bolas de fuego y demás
 * proyectiles que alcanzan a quien la lanza no le hacen nada y salen rebotados hacia
 * atrás (ahora "disparados" por quien la lanzó: si alcanzan a alguien, el daño es suyo).
 * abilities.yml: duration (segundos de escudo), speed-multiplier (velocidad del rebote).
 *
 * Es un Listener: AbilityModule lo registra porque escucha los impactos.
 */
public class DeflectAbility implements CatalogAbility<DeflectAbility.Settings>, Listener {

    public record Settings(int durationTicks, double speedMultiplier) {
    }

    /** Quien tiene el escudo → su multiplicador. Se quita con una tarea al terminar. */
    private final Map<UUID, Shield> shields = new HashMap<>();

    /** Un escudo activo (objeto propio: así una tarea vieja no quita un escudo nuevo). */
    private record Shield(double speedMultiplier) {
    }

    @Override
    public String id() {
        return "desviar";
    }

    @Override
    public Settings parse(SettingsReader reader) {
        return new Settings(reader.positiveTicks("duration"), reader.positiveNumber("speed-multiplier"));
    }

    @Override
    public void execute(AbilityContext context, Settings settings, AbilityTools tools) {
        UUID id = context.caster().getUniqueId();
        Shield shield = new Shield(settings.speedMultiplier());
        shields.put(id, shield);
        tools.runLater(() -> shields.remove(id, shield), settings.durationTicks());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHit(ProjectileHitEvent event) {
        Entity hit = event.getHitEntity();
        if (hit == null || shields.isEmpty()) {
            return;
        }
        Shield shield = shields.get(hit.getUniqueId());
        if (shield == null) {
            return;
        }
        event.setCancelled(true);
        Projectile projectile = event.getEntity();
        projectile.setVelocity(projectile.getVelocity().multiply(-shield.speedMultiplier()));
        if (projectile instanceof Fireball fireball) {
            fireball.setAcceleration(fireball.getAcceleration().multiply(-shield.speedMultiplier()));
        }
        if (hit instanceof LivingEntity living) {
            projectile.setShooter(living);
        }
    }
}
