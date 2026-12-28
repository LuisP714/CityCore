package com.mineglicht.citycore.ability.internal;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;

import com.mineglicht.citycore.ability.api.AbilityContext;
import com.mineglicht.citycore.ability.api.AbilityService;
import com.mineglicht.citycore.ability.api.CastResult;
import com.mineglicht.citycore.ability.internal.AbilityCatalog.Loaded;
import com.mineglicht.citycore.ability.internal.AbilityCatalog.Warning;

/**
 * Lo común a todas las habilidades: comprobar, enfriamiento, aviso previo y efecto.
 * Hilo principal.
 */
public class AbilityServiceImpl implements AbilityService {

    private final AbilityCatalog catalog;
    private final Cooldowns cooldowns;
    private final AbilityTools tools;
    private final Logger logger;

    public AbilityServiceImpl(AbilityCatalog catalog, Cooldowns cooldowns, AbilityTools tools, Logger logger) {
        this.catalog = catalog;
        this.cooldowns = cooldowns;
        this.tools = tools;
        this.logger = logger;
    }

    @Override
    public CastResult cast(String abilityId, AbilityContext context) {
        return cast(abilityId, context, false);
    }

    /** Para /cc ability: sin mirar el enfriamiento (pero lo empieza igual). */
    public CastResult castIgnoringCooldown(String abilityId, AbilityContext context) {
        return cast(abilityId, context, true);
    }

    private CastResult cast(String abilityId, AbilityContext context, boolean ignoreCooldown) {
        Optional<Loaded<?>> found = catalog.get(abilityId);
        if (found.isEmpty()) {
            return CastResult.UNKNOWN;
        }
        LivingEntity caster = context.caster();
        if (!caster.isValid() || caster.isDead()) {
            return CastResult.INVALID_CASTER;
        }
        UUID casterId = caster.getUniqueId();
        if (!ignoreCooldown && cooldowns.remainingNanos(casterId, abilityId) > 0) {
            return CastResult.ON_COOLDOWN;
        }
        Loaded<?> ability = found.get();
        cooldowns.start(casterId, abilityId, ability.common().cooldownTicks());

        long warning = ability.common().warningTicks();
        if (warning <= 0) {
            execute(abilityId, ability, context);
        } else {
            telegraph(caster);
            tools.runLater(() -> {
                // Pudo morir o descargarse durante el aviso: entonces no pasa nada.
                if (caster.isValid() && !caster.isDead()) {
                    execute(abilityId, ability, context);
                }
            }, warning);
        }
        return CastResult.CAST;
    }

    /** Aviso previo: sonido y partículas sobre quien la lanza, para que los jugadores puedan reaccionar. */
    private void telegraph(LivingEntity caster) {
        Warning warning = catalog.warning();
        Location at = caster.getEyeLocation();
        caster.getWorld().playSound(at, warning.sound(), 1.0f, 1.0f);
        caster.getWorld().spawnParticle(warning.particle(), at, warning.particleCount(), 0.4, 0.4, 0.4, 0.05);
    }

    private void execute(String abilityId, Loaded<?> ability, AbilityContext context) {
        try {
            ability.execute(context, tools);
        } catch (RuntimeException e) {
            // Un fallo en una habilidad no debe tumbar a quien la lanzó (Gólem, asedio...).
            logger.log(Level.SEVERE, "Habilidades: error al ejecutar '" + abilityId + "'.", e);
        }
    }

    @Override
    public boolean isReady(UUID casterId, String abilityId) {
        return catalog.get(abilityId).isPresent() && cooldowns.remainingNanos(casterId, abilityId) == 0;
    }

    @Override
    public long remainingCooldownMillis(UUID casterId, String abilityId) {
        return TimeUnit.NANOSECONDS.toMillis(cooldowns.remainingNanos(casterId, abilityId));
    }

    @Override
    public void clearCooldowns(UUID casterId) {
        cooldowns.clear(casterId);
    }

    @Override
    public Set<String> abilityIds() {
        return catalog.ids();
    }

    @Override
    public boolean isAbilityEntity(Entity entity) {
        return entity != null && tools.entities().isTemporary(entity);
    }
}
