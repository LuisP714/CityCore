package com.mineglicht.citycore.jp.internal.listeners;

import java.util.Optional;

import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;

import com.mineglicht.citycore.core.message.MessageService;
import com.mineglicht.citycore.jp.internal.JpServiceImpl;
import com.mineglicht.citycore.jp.internal.NoticeLimiter;
import com.mineglicht.citycore.jp.internal.RequirementService;
import com.mineglicht.citycore.jp.internal.RequirementService.Rule;

import io.papermc.paper.event.entity.EntityLoadCrossbowEvent;
import net.kyori.adventure.text.Component;

/**
 * Usar objetos con JP (paso 3.3): sin el saldo mínimo (require) del objeto no se
 * puede romper bloques con la herramienta, golpear con el arma, disparar el arco,
 * cargar la ballesta ni lanzar el tridente (ni usar su impulso). Lo demás queda libre.
 * Usar no cuesta JP. Nada se destruye: solo se cancela la acción.
 */
public class UseListener implements Listener {

    private final JpServiceImpl jp;
    private final RequirementService requirements;
    private final NoticeLimiter notices;
    private final MessageService messages;

    public UseListener(JpServiceImpl jp, RequirementService requirements, NoticeLimiter notices,
                       MessageService messages) {
        this.jp = jp;
        this.requirements = requirements;
        this.notices = notices;
        this.messages = messages;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        if (blocked(player, player.getInventory().getItemInMainHand())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        // Golpes cuerpo a cuerpo (también el barrido de la espada); las flechas se frenan al disparar.
        if (event.getDamager() instanceof Player player
                && blocked(player, player.getInventory().getItemInMainHand())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onShoot(EntityShootBowEvent event) {
        if (event.getEntity() instanceof Player player && blocked(player, event.getBow())) {
            event.setCancelled(true); // la flecha no se gasta
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onLoadCrossbow(EntityLoadCrossbowEvent event) {
        if (event.getEntity() instanceof Player player && blocked(player, event.getCrossbow())) {
            event.setCancelled(true);
        }
    }

    // El tridente se frena al empezar a cargarlo: cancelar el lanzamiento ya en el aire podría
    // dejar el tridente fuera del inventario. Sin ignoreCancelled: el clic al aire viene "cancelado".
    @EventHandler(priority = EventPriority.HIGH)
    public void onStartTrident(PlayerInteractEvent event) {
        if (event.useItemInHand() == Event.Result.DENY
                || (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK)) {
            return;
        }
        ItemStack item = event.getItem();
        if (item != null && item.getType() == Material.TRIDENT && blocked(event.getPlayer(), item)) {
            event.setUseItemInHand(Event.Result.DENY);
        }
    }

    /** true si el jugador no puede usar el objeto (y se le avisa). */
    private boolean blocked(Player player, ItemStack item) {
        if (item == null || item.isEmpty() || player.getGameMode() == GameMode.CREATIVE
                || player.hasPermission(MiningListener.BYPASS_PERMISSION)) {
            return false;
        }
        Optional<Rule> rule = requirements.itemRule(item.getType().name());
        if (rule.isEmpty()) {
            return false;
        }
        long balance = jp.getBalance(player.getUniqueId());
        if (balance >= rule.get().require()) {
            return false;
        }
        if (notices.tryNotify(player.getUniqueId())) {
            messages.send(player, "jp.use.requirement", "item", Component.translatable(item.getType()),
                    "require", rule.get().require(), "balance", balance);
        }
        return true;
    }
}
