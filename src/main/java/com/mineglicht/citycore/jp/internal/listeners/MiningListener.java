package com.mineglicht.citycore.jp.internal.listeners;

import java.util.Optional;
import java.util.logging.Logger;

import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import com.mineglicht.citycore.core.message.MessageService;
import com.mineglicht.citycore.jp.api.SpendResult;
import com.mineglicht.citycore.jp.internal.JpServiceImpl;
import com.mineglicht.citycore.jp.internal.NoticeLimiter;
import com.mineglicht.citycore.jp.internal.RequirementService;
import com.mineglicht.citycore.jp.internal.RequirementService.Rule;

import net.kyori.adventure.text.Component;

/**
 * Minería con JP (paso 3.2):
 * 1. Al romper (HIGH): si el jugador no llega al requisito o no puede pagar el
 *    coste, se cancela la rotura y se le avisa (sin llenar el chat).
 * 2. Si la rotura se completó (MONITOR, ignoreCancelled: no llega aquí si algún
 *    plugin la canceló), se descuenta el coste.
 * Las explosiones no rompen los bloques con regla: si no, con TNT se sacarían
 * minerales sin JP.
 *
 * Creativo y el permiso citycore.admin.jp.bypass ignoran requisitos y costes.
 */
public class MiningListener implements Listener {

    public static final String BYPASS_PERMISSION = "citycore.admin.jp.bypass";

    private final JpServiceImpl jp;
    private final RequirementService requirements;
    private final NoticeLimiter notices;
    private final MessageService messages;
    private final Logger logger;

    public MiningListener(JpServiceImpl jp, RequirementService requirements, NoticeLimiter notices,
                          MessageService messages, Logger logger) {
        this.jp = jp;
        this.requirements = requirements;
        this.notices = notices;
        this.messages = messages;
        this.logger = logger;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        Optional<Rule> rule = ruleFor(player, event.getBlock());
        if (rule.isEmpty()) {
            return;
        }
        long balance = jp.getBalance(player.getUniqueId());
        switch (RequirementService.check(balance, rule.get())) {
            case OK -> { }
            case BELOW_REQUIREMENT -> {
                event.setCancelled(true);
                notify(player, "jp.mining.requirement", event.getBlock().getType(), rule.get(), balance);
            }
            case CANNOT_AFFORD -> {
                event.setCancelled(true);
                notify(player, "jp.mining.cost", event.getBlock().getType(), rule.get(), balance);
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreakCompleted(BlockBreakEvent event) {
        Player player = event.getPlayer();
        Optional<Rule> rule = ruleFor(player, event.getBlock());
        if (rule.isEmpty() || rule.get().cost() == 0) {
            return;
        }
        Material type = event.getBlock().getType();
        if (jp.spend(player.getUniqueId(), rule.get().cost(), "minería " + type.name()) != SpendResult.OK) {
            // No debería pasar: el saldo se comprobó en este mismo evento.
            logger.warning("No se pudo cobrar la extracción de " + type.name() + " a " + player.getName() + ".");
            return;
        }
        messages.actionBar(player, "jp.mining.charged", "block", blockName(type), "cost", rule.get().cost(),
                "balance", jp.getBalance(player.getUniqueId()));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        event.blockList().removeIf(this::hasRule);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        event.blockList().removeIf(this::hasRule);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        notices.forget(event.getPlayer().getUniqueId());
    }

    /** Regla del bloque, o vacío si es libre o el jugador no paga (creativo o bypass). */
    private Optional<Rule> ruleFor(Player player, Block block) {
        if (player.getGameMode() == GameMode.CREATIVE || player.hasPermission(BYPASS_PERMISSION)) {
            return Optional.empty();
        }
        return requirements.miningRule(block.getType().name());
    }

    private boolean hasRule(Block block) {
        return requirements.miningRule(block.getType().name()).isPresent();
    }

    private void notify(Player player, String key, Material type, Rule rule, long balance) {
        if (notices.tryNotify(player.getUniqueId())) {
            messages.send(player, key, "block", blockName(type), "require", rule.require(), "cost", rule.cost(),
                    "balance", balance);
        }
    }

    /** Nombre del bloque en el idioma del jugador ("Mena de hierro"). */
    private static Component blockName(Material type) {
        return Component.translatable(type);
    }
}
