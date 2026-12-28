package com.mineglicht.citycore.jp.internal.listeners;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

import org.bukkit.GameMode;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Ageable;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import com.mineglicht.citycore.core.message.MessageService;
import com.mineglicht.citycore.infection.api.InfectionService;
import com.mineglicht.citycore.jp.api.JpService;
import com.mineglicht.citycore.jp.internal.AntiExploitService;
import com.mineglicht.citycore.jp.internal.JpEarningEngine;
import com.mineglicht.citycore.jp.internal.JpEarningEngine.Activity;
import com.mineglicht.citycore.jp.internal.JpEarningEngine.Reward;

/**
 * Obtención de JP (paso 3.4): minería, cosecha y mobs. La distancia va en DistanceTracker.
 * Todo en MONITOR con ignoreCancelled: solo cuenta lo que de verdad ocurrió.
 * En creativo no se gana JP.
 *
 * Antiexploit:
 * - Un mineral colocado por un jugador se apunta (AntiExploitService) y no da JP al romperlo.
 *   Si un pistón lo mueve, la marca se mueve con él.
 * - Solo cuentan los cultivos maduros (la espera de crecimiento ya es el límite).
 * - Solo cuentan los mobs hostiles que mató un jugador, y no los de orígenes excluidos (spawner, huevo...).
 * - Los infectados y sus refuerzos (paso 11) no dan el JP normal: su JP lo da SYS-07 Recompensas.
 */
public class EarningListener implements Listener {

    private final JpEarningEngine engine;
    private final AntiExploitService antiExploit;
    private final JpService jp;
    private final MessageService messages;
    private final Supplier<Optional<InfectionService>> infection;

    /** @param infection la infección (paso 11), pedida en cada uso: depende de jp, así que no puede ser dependencia */
    public EarningListener(JpEarningEngine engine, AntiExploitService antiExploit, JpService jp,
                           MessageService messages, Supplier<Optional<InfectionService>> infection) {
        this.infection = infection;
        this.engine = engine;
        this.antiExploit = antiExploit;
        this.jp = jp;
        this.messages = messages;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        Block block = event.getBlockPlaced();
        if (engine.miningReward(block.getType().name()).isPresent()) {
            antiExploit.markPlaced(block);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Block block = event.getBlock();
        Player player = event.getPlayer();
        String type = block.getType().name();

        Optional<Reward> mining = engine.miningReward(type);
        if (mining.isPresent()) {
            if (antiExploit.isPlaced(block)) {
                antiExploit.unmark(block); // lo colocó un jugador: no da JP
            } else if (player.getGameMode() != GameMode.CREATIVE) {
                earn(player, Activity.MINING, mining.get());
            }
            return;
        }
        Optional<Reward> harvest = engine.harvestReward(type);
        if (harvest.isPresent() && block.getBlockData() instanceof Ageable crop
                && crop.getAge() == crop.getMaximumAge() && player.getGameMode() != GameMode.CREATIVE) {
            earn(player, Activity.HARVEST, harvest.get());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMobDeath(EntityDeathEvent event) {
        LivingEntity entity = event.getEntity();
        Player killer = entity.getKiller();
        if (!(entity instanceof Enemy) || killer == null || killer.getGameMode() == GameMode.CREATIVE) {
            return;
        }
        // Infectados y refuerzos (paso 11): no dan el JP normal; el suyo lo da SYS-07 Recompensas.
        if (infection.get().map(service -> service.tierOf(entity) > 0 || service.isReinforcement(entity))
                .orElse(false)) {
            return;
        }
        engine.mobKillReward(entity.getEntitySpawnReason()).ifPresent(reward -> earn(killer, Activity.MOB_KILL, reward));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent event) {
        moveMarks(event.getBlocks(), event.getDirection());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent event) {
        moveMarks(event.getBlocks(), event.getDirection());
    }

    // Una explosión puede romper un mineral libre (carbón) que estaba marcado: se borra su marca.
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        unmarkAll(event.blockList());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        unmarkAll(event.blockList());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        engine.forget(event.getPlayer().getUniqueId());
    }

    /** Los bloques marcados que mueve el pistón llevan la marca a su nueva posición. */
    private void moveMarks(List<Block> moved, BlockFace direction) {
        List<Block> marked = new ArrayList<>();
        for (Block block : moved) {
            if (engine.miningReward(block.getType().name()).isPresent() && antiExploit.isPlaced(block)) {
                marked.add(block);
            }
        }
        // Primero se quitan todas y después se ponen: un bloque puede ocupar el sitio de otro marcado.
        marked.forEach(antiExploit::unmark);
        marked.forEach(block -> antiExploit.markPlaced(block.getRelative(direction)));
    }

    private void unmarkAll(List<Block> blocks) {
        for (Block block : blocks) {
            if (engine.miningReward(block.getType().name()).isPresent()) {
                antiExploit.unmark(block);
            }
        }
    }

    private void earn(Player player, Activity activity, Reward reward) {
        long earned = engine.tryEarn(player.getUniqueId(), activity, reward);
        if (earned > 0) {
            notifyEarned(messages, jp, player, activity, earned);
        }
    }

    /** "+1 JP · minería · saldo 12" en la barra de acción (también lo usa DistanceTracker). */
    static void notifyEarned(MessageService messages, JpService jp, Player player, Activity activity, long amount) {
        messages.actionBar(player, "jp.earned." + activity.key(), "amount", amount,
                "balance", jp.getBalance(player.getUniqueId()));
    }
}
