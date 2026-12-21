package com.mineglicht.citycore.jp.internal.listeners;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.logging.Logger;

import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.CrafterCraftEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.SmithItemEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.SmithingInventory;

import com.mineglicht.citycore.core.message.MessageService;
import com.mineglicht.citycore.jp.api.SpendResult;
import com.mineglicht.citycore.jp.internal.JpServiceImpl;
import com.mineglicht.citycore.jp.internal.NoticeLimiter;
import com.mineglicht.citycore.jp.internal.RequirementService;
import com.mineglicht.citycore.jp.internal.RequirementService.Rule;

import net.kyori.adventure.text.Component;

/**
 * Fabricación con JP (paso 3.3), en la mesa de crafteo y en la de herrería (mejora a netherita):
 * 1. Al sacar el resultado (HIGH): si el jugador no llega al requisito o no puede
 *    pagar todas las unidades, se cancela y se le avisa.
 * 2. Si se fabricó (MONITOR, ignoreCancelled), se descuenta craft-cost por unidad.
 *
 * Unidades: un clic normal saca un resultado; shift-click saca tantos como alcancen
 * los materiales y quepan en el inventario. Los clics en los que no se puede saber
 * cuántos saldrían (por ejemplo, Ctrl+Q) se cancelan con un objeto con regla.
 * Reparar (juntar dos picos gastados) o adornar en la herrería no es fabricar:
 * el mismo objeto ya está entre los materiales, así que no se cobra.
 * El crafter (crafteo automático) no fabrica objetos con regla: no hay jugador a quien cobrar.
 */
public class CraftListener implements Listener {

    private final JpServiceImpl jp;
    private final RequirementService requirements;
    private final NoticeLimiter notices;
    private final MessageService messages;
    private final Logger logger;

    /** Lo que saca un clic: el objeto, cuántas unidades (0 = clic no permitido) y su regla. */
    private record Craft(Material type, int units, Rule rule) {
    }

    public CraftListener(JpServiceImpl jp, RequirementService requirements, NoticeLimiter notices,
                         MessageService messages, Logger logger) {
        this.jp = jp;
        this.requirements = requirements;
        this.notices = notices;
        this.messages = messages;
        this.logger = logger;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCraft(CraftItemEvent event) {
        check(event, event.getInventory().getResult(), Arrays.asList(event.getInventory().getMatrix()));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCraftCompleted(CraftItemEvent event) {
        charge(event, event.getInventory().getResult(), Arrays.asList(event.getInventory().getMatrix()));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSmith(SmithItemEvent event) {
        check(event, event.getInventory().getResult(), smithingInputs(event.getInventory()));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSmithCompleted(SmithItemEvent event) {
        charge(event, event.getInventory().getResult(), smithingInputs(event.getInventory()));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCrafter(CrafterCraftEvent event) {
        // Sin jugador no hay a quién cobrar: si no, un crafter fabricaría picos de diamante sin JP.
        if (requirements.itemRule(event.getResult().getType().name()).isPresent()) {
            event.setCancelled(true);
        }
    }

    private void check(InventoryClickEvent event, ItemStack result, List<ItemStack> inputs) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        Craft craft = craftOf(event, player, result, inputs);
        if (craft == null) {
            return;
        }
        if (craft.units() == 0) {
            event.setCancelled(true);
            return;
        }
        long balance = jp.getBalance(player.getUniqueId());
        switch (RequirementService.check(balance, craft.rule(), craft.units())) {
            case OK -> { }
            case BELOW_REQUIREMENT -> {
                event.setCancelled(true);
                notify(player, "jp.craft.requirement", craft, balance);
            }
            case CANNOT_AFFORD -> {
                event.setCancelled(true);
                notify(player, "jp.craft.cost", craft, balance);
            }
        }
    }

    private void charge(InventoryClickEvent event, ItemStack result, List<ItemStack> inputs) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        Craft craft = craftOf(event, player, result, inputs);
        if (craft == null || craft.units() == 0 || craft.rule().cost() == 0) {
            return;
        }
        long total = RequirementService.totalCost(craft.rule(), craft.units());
        String reason = "fabricación " + craft.units() + "x " + craft.type().name();
        if (jp.spend(player.getUniqueId(), total, reason) != SpendResult.OK) {
            // No debería pasar: el saldo se comprobó en este mismo evento.
            logger.warning("No se pudo cobrar la " + reason + " a " + player.getName() + ".");
            return;
        }
        messages.actionBar(player, "jp.craft.charged", "item", itemName(craft.type()), "units", craft.units(),
                "cost", total, "balance", jp.getBalance(player.getUniqueId()));
    }

    /** Lo que fabricaría este clic, o null si no tiene regla, no es fabricar o el jugador no paga. */
    private Craft craftOf(InventoryClickEvent event, Player player, ItemStack result, List<ItemStack> inputs) {
        if (result == null || result.isEmpty() || exempt(player)) {
            return null;
        }
        Optional<Rule> rule = requirements.itemRule(result.getType().name());
        if (rule.isEmpty()) {
            return null;
        }
        for (ItemStack input : inputs) {
            if (input != null && input.getType() == result.getType()) {
                return null; // reparar o adornar: el objeto ya existía
            }
        }
        return new Craft(result.getType(), units(event, player.getInventory(), result, inputs), rule.get());
    }

    /**
     * Unidades que saldrán con este clic, o 0 si no se permite. Ante la duda se devuelve 0
     * (se cancela): es mejor un clic que no hace nada que un objeto fabricado sin pagar.
     */
    private static int units(InventoryClickEvent event, PlayerInventory inventory, ItemStack result,
                             List<ItemStack> inputs) {
        int perCraft = result.getAmount();
        return switch (event.getClick()) {
            case LEFT, RIGHT -> fitsOnCursor(event.getCursor(), result) ? perCraft : 0;
            case NUMBER_KEY -> isEmpty(inventory.getItem(event.getHotbarButton())) ? perCraft : 0;
            case SWAP_OFFHAND -> isEmpty(inventory.getItemInOffHand()) ? perCraft : 0;
            case DROP -> perCraft;
            case SHIFT_LEFT, SHIFT_RIGHT -> Math.min(maxCrafts(inputs), space(inventory, result) / perCraft) * perCraft;
            default -> 0; // Ctrl+Q y otros: no se sabe cuántos saldrían
        };
    }

    /** Veces que alcanzan los materiales: cada fabricación gasta uno de cada casilla. */
    private static int maxCrafts(List<ItemStack> inputs) {
        int crafts = Integer.MAX_VALUE;
        for (ItemStack input : inputs) {
            if (!isEmpty(input)) {
                crafts = Math.min(crafts, input.getAmount());
            }
        }
        return crafts == Integer.MAX_VALUE ? 0 : crafts;
    }

    /** Cuántos objetos como result caben en el inventario (shift-click los manda ahí). */
    private static int space(PlayerInventory inventory, ItemStack result) {
        int space = 0;
        for (ItemStack slot : inventory.getStorageContents()) {
            if (isEmpty(slot)) {
                space += result.getMaxStackSize();
            } else if (slot.isSimilar(result)) {
                space += Math.max(0, slot.getMaxStackSize() - slot.getAmount());
            }
        }
        return space;
    }

    private static boolean fitsOnCursor(ItemStack cursor, ItemStack result) {
        return isEmpty(cursor)
                || (cursor.isSimilar(result) && cursor.getAmount() + result.getAmount() <= cursor.getMaxStackSize());
    }

    private static List<ItemStack> smithingInputs(SmithingInventory inventory) {
        return Arrays.asList(inventory.getInputTemplate(), inventory.getInputEquipment(), inventory.getInputMineral());
    }

    private static boolean isEmpty(ItemStack item) {
        return item == null || item.isEmpty();
    }

    private static boolean exempt(Player player) {
        return player.getGameMode() == GameMode.CREATIVE || player.hasPermission(MiningListener.BYPASS_PERMISSION);
    }

    private void notify(Player player, String key, Craft craft, long balance) {
        if (notices.tryNotify(player.getUniqueId())) {
            messages.send(player, key, "item", itemName(craft.type()), "require", craft.rule().require(),
                    "units", craft.units(), "cost", RequirementService.totalCost(craft.rule(), craft.units()),
                    "balance", balance);
        }
    }

    /** Nombre del objeto en el idioma del jugador ("Pico de diamante"). */
    private static Component itemName(Material type) {
        return Component.translatable(type);
    }
}
