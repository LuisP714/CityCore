package com.mineglicht.citycore.ability.internal;

import org.bukkit.plugin.Plugin;

/**
 * Lo que reciben las habilidades para hacer su efecto sin dejar nada atrás:
 * bloques y entidades temporales (se limpian solos) y tareas para más tarde.
 */
public record AbilityTools(Plugin plugin, TemporaryBlocks blocks, TemporaryEntities entities) {

    /** Ejecuta algo dentro de unos ticks, en el hilo principal. */
    public void runLater(Runnable task, long ticks) {
        plugin.getServer().getScheduler().runTaskLater(plugin, task, Math.max(1, ticks));
    }

    /**
     * Repite algo cada "period" ticks durante "duration" ticks (la primera vez, ya), en el
     * hilo principal. Para zonas que duran (Humo): revisan cada cierto tiempo, nunca cada tick.
     */
    public void repeat(Runnable task, long period, long duration) {
        long step = Math.max(1, period);
        long[] elapsed = {0};
        plugin.getServer().getScheduler().runTaskTimer(plugin, timer -> {
            if (elapsed[0] >= duration) {
                timer.cancel();
                return;
            }
            elapsed[0] += step;
            task.run();
        }, 0, step);
    }
}
