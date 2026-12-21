package com.mineglicht.citycore.jp.internal.listeners;

import java.util.Optional;

import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockDispenseArmorEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import com.mineglicht.citycore.core.message.MessageService;
import com.mineglicht.citycore.jp.internal.JpServiceImpl;
import com.mineglicht.citycore.jp.internal.NoticeLimiter;
import com.mineglicht.citycore.jp.internal.RequirementService;
import com.mineglicht.citycore.jp.internal.RequirementService.Rule;

import net.kyori.adventure.text.Component;

/**
 * Equipar armaduras con JP (paso 3.3): sin el saldo mínimo (require) no se puede
 * poner la pieza. Se impide por todos los caminos de vanilla: colocarla en la
 * casilla de armadura (clic, tecla numérica, F o arrastrando), shift-click desde el
 * inventario, clic derecho con la pieza en la mano y un dispensador.
 * Equipar no cuesta JP. Nada se destruye: la acción se cancela y la pieza se queda donde estaba.
 * Si el saldo baja después, lo ya equipado no se quita.
 */
public class EquipListener implements Listener {

    private final JpServiceImpl jp;
    private final RequirementService requirements;
    private final NoticeLimiter notices;
    private final MessageService messages;

    public EquipListener(JpServiceImpl jp, RequirementService requirements, NoticeLimiter notices,
                         MessageService messages) {
        this.jp = jp;
        this.requirements = requirements;
        this.notices = notices;
        this.messages = messages;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onClick(InventoryClickEvent event) {
        if (event.getWhoClicked() instanceof Player player && blocked(player, incomingArmor(event, player))) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDrag(InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        InventoryView view = event.getView();
        boolean ontoArmor = event.getRawSlots().stream()
                .anyMatch(slot -> view.getSlotType(slot) == InventoryType.SlotType.ARMOR);
        if (ontoArmor && blocked(player, event.getOldCursor())) {
            event.setCancelled(true);
        }
    }

    // Sin ignoreCancelled: Bukkit marca como cancelado el clic derecho al aire.
    @EventHandler(priority = EventPriority.HIGH)
    public void onRightClick(PlayerInteractEvent event) {
        if (event.useItemInHand() == Event.Result.DENY
                || (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK)) {
            return;
        }
        ItemStack item = event.getItem();
        if (item != null && isPlayerArmor(item.getType().getEquipmentSlot()) && blocked(event.getPlayer(), item)) {
            event.setUseItemInHand(Event.Result.DENY);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDispense(BlockDispenseArmorEvent event) {
        if (event.getTargetEntity() instanceof Player player && blocked(player, event.getItem())) {
            event.setCancelled(true); // la pieza se queda en el dispensador
        }
    }

    /** La pieza que este clic pondría en una casilla de armadura, o null si no pone ninguna. */
    private static ItemStack incomingArmor(InventoryClickEvent event, Player player) {
        PlayerInventory inventory = player.getInventory();
        if (event.getSlotType() == InventoryType.SlotType.ARMOR) {
            return switch (event.getClick()) {
                case NUMBER_KEY -> inventory.getItem(event.getHotbarButton());
                case SWAP_OFFHAND -> inventory.getItemInOffHand();
                default -> event.getCursor();
            };
        }
        // Shift-click en el inventario propio (sin cofre abierto) pone la armadura si su casilla está libre.
        if (event.isShiftClick() && event.getView().getTopInventory().getType() == InventoryType.CRAFTING
                && event.getClickedInventory() instanceof PlayerInventory) {
            ItemStack item = event.getCurrentItem();
            if (item != null && !item.isEmpty()) {
                EquipmentSlot slot = item.getType().getEquipmentSlot();
                ItemStack worn = inventory.getItem(slot);
                if (isPlayerArmor(slot) && (worn == null || worn.isEmpty())) {
                    return item;
                }
            }
        }
        return null;
    }

    private static boolean isPlayerArmor(EquipmentSlot slot) {
        return switch (slot) {
            case HEAD, CHEST, LEGS, FEET -> true;
            default -> false;
        };
    }

    /** true si el jugador no puede equipar la pieza (y se le avisa). */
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
            messages.send(player, "jp.equip.requirement", "item", Component.translatable(item.getType()),
                    "require", rule.get().require(), "balance", balance);
        }
        return true;
    }
}
