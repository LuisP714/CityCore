package com.mineglicht.citycore.jp.internal.listeners;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.bukkit.GameMode;
import org.bukkit.Server;
import org.bukkit.Statistic;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

import com.mineglicht.citycore.core.message.MessageService;
import com.mineglicht.citycore.jp.api.JpService;
import com.mineglicht.citycore.jp.internal.JpEarningEngine;
import com.mineglicht.citycore.jp.internal.JpEarningEngine.Activity;
import com.mineglicht.citycore.jp.internal.JpEarningEngine.DistanceRule;

/**
 * Obtención de JP por distancia recorrida (paso 3.4). Se ejecuta una vez por segundo.
 *
 * Rendimiento: no usa PlayerMoveEvent (salta decenas de veces por segundo por
 * jugador). Lee las estadísticas de vanilla "caminado", "corrido" y "agachado"
 * (en centímetros), que Minecraft ya lleva, y mira cuánto subieron desde la última vez.
 *
 * Antiexploit: esas estadísticas no cuentan botes, carritos, caballos, élitros,
 * nadar ni teletransportes, así que una granja AFK en un bote o una corriente de
 * agua no da JP. Además, cada lectura tiene un tope (jp.earning.distance.max-per-second)
 * contra velocidades imposibles. La distancia acumulada no se guarda: se pierde al reiniciar.
 */
public class DistanceTracker implements Runnable, Listener {

    private static final long CM_PER_BLOCK = 100;

    private final JpEarningEngine engine;
    private final JpService jp;
    private final MessageService messages;
    private final Server server;

    /** Última lectura de la estadística (cm) y distancia acumulada sin premiar (cm), por jugador. */
    private final Map<UUID, Long> lastReading = new HashMap<>();
    private final Map<UUID, Long> pending = new HashMap<>();

    public DistanceTracker(JpEarningEngine engine, JpService jp, MessageService messages, Server server) {
        this.engine = engine;
        this.jp = jp;
        this.messages = messages;
        this.server = server;
    }

    @Override
    public void run() {
        DistanceRule rule = engine.distance();
        long everyCm = rule.everyBlocks() * CM_PER_BLOCK;
        long maxCm = rule.maxPerSecond() * CM_PER_BLOCK;
        for (Player player : server.getOnlinePlayers()) {
            UUID id = player.getUniqueId();
            long reading = player.getStatistic(Statistic.WALK_ONE_CM) + player.getStatistic(Statistic.SPRINT_ONE_CM)
                    + player.getStatistic(Statistic.CROUCH_ONE_CM);
            Long last = lastReading.put(id, reading);
            // Primera lectura (recién conectado) o en creativo/espectador: solo se toma la referencia.
            if (last == null || player.getGameMode() == GameMode.CREATIVE
                    || player.getGameMode() == GameMode.SPECTATOR) {
                continue;
            }
            long walked = Math.min(Math.max(0, reading - last), maxCm);
            if (walked == 0) {
                continue;
            }
            long total = pending.getOrDefault(id, 0L) + walked;
            long earned = 0;
            while (total >= everyCm) {
                total -= everyCm;
                earned += engine.tryEarn(id, Activity.DISTANCE, rule.reward());
            }
            pending.put(id, total);
            if (earned > 0) {
                EarningListener.notifyEarned(messages, jp, player, Activity.DISTANCE, earned);
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        lastReading.remove(event.getPlayer().getUniqueId());
        pending.remove(event.getPlayer().getUniqueId());
    }
}
