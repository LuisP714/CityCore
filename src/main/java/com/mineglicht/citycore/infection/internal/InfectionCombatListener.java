package com.mineglicht.citycore.infection.internal;

import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;

/**
 * Primer combate de un infectado con un jugador (golpee él o le golpeen, también con
 * proyectiles): tira una sola vez el dado de refuerzos (11.2). La tirada queda marcada en el
 * PDC del mob; los refuerzos nunca tiran.
 */
public class InfectionCombatListener implements Listener {

    private final TierApplier applier;
    private final ReinforcementSpawner spawner;

    public InfectionCombatListener(TierApplier applier, ReinforcementSpawner spawner) {
        this.applier = applier;
        this.spawner = spawner;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        Entity victim = event.getEntity();
        // Quien causó el daño: para una flecha, quien la disparó.
        Entity causing = event.getDamageSource().getCausingEntity();
        LivingEntity infected;
        Player player;
        if (victim instanceof Player hurt && causing instanceof LivingEntity mob) {
            infected = mob;
            player = hurt;
        } else if (causing instanceof Player attacker && victim instanceof LivingEntity mob) {
            infected = mob;
            player = attacker;
        } else {
            return;
        }
        if (applier.tierOf(infected) == 0 || applier.hasRolled(infected)
                || !InfectionSpawnListener.counts(player)) {
            return;
        }
        applier.markRolled(infected);
        spawner.call(infected, player);
    }
}
