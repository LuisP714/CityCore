package com.mineglicht.citycore.items.internal;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import com.mineglicht.citycore.items.api.CustomItems;
import com.mineglicht.citycore.items.internal.ItemCatalog.ItemDefinition;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;

/**
 * Crea y reconoce los ítems de items.yml (es el CustomItems del ServiceRegistry).
 *
 * Cada ítem lleva:
 * - item_model: su aspecto, del resource pack (si items.yml no lo pone, el del ítem base);
 * - nombre y lore en MiniMessage, sin la cursiva que Minecraft pone a los nombres cambiados
 *   (salvo que el texto la pida);
 * - su id en el PDC (clave citycore:item-id): así se reconoce aunque un jugador lo renombre
 *   en el yunque.
 *
 * El catálogo se pide en cada uso: /cc reload lo cambia entero. Un ítem ya entregado
 * conserva su nombre y aspecto; si su id desaparece de items.yml, idOf lo sigue diciendo.
 */
public class ItemFactory implements CustomItems {

    private final Supplier<ItemCatalog> catalog;
    private final NamespacedKey idKey;
    private final MiniMessage miniMessage = MiniMessage.miniMessage();

    public ItemFactory(Plugin plugin, Supplier<ItemCatalog> catalog) {
        this.catalog = catalog;
        this.idKey = new NamespacedKey(plugin, "item-id");
    }

    @Override
    public Optional<ItemStack> create(String id, int amount) {
        Optional<ItemDefinition> found = catalog.get().get(id);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        ItemDefinition definition = found.get();
        // El nombre ya se comprobó al leer items.yml.
        ItemStack item = new ItemStack(Material.matchMaterial(definition.material()));
        if (amount < 1 || amount > item.getMaxStackSize()) {
            throw new IllegalArgumentException("Cantidad no válida para " + id + ": " + amount
                    + " (de 1 a " + item.getMaxStackSize() + ").");
        }
        item.setAmount(amount);
        item.editMeta(meta -> apply(meta, definition));
        return Optional.of(item);
    }

    private void apply(ItemMeta meta, ItemDefinition definition) {
        meta.customName(text(definition.name()));
        if (!definition.lore().isEmpty()) {
            List<Component> lore = definition.lore().stream().map(this::text).toList();
            meta.lore(lore);
        }
        if (definition.model() != null) {
            meta.setItemModel(NamespacedKey.fromString(definition.model()));
        }
        meta.getPersistentDataContainer().set(idKey, PersistentDataType.STRING, definition.id());
    }

    /** MiniMessage → texto, sin cursiva salvo que el propio texto la pida. */
    private Component text(String miniMessageText) {
        return miniMessage.deserialize(miniMessageText).decorationIfAbsent(TextDecoration.ITALIC,
                TextDecoration.State.FALSE);
    }

    @Override
    public Optional<String> idOf(ItemStack item) {
        if (item == null || !item.hasItemMeta()) {
            return Optional.empty();
        }
        return Optional.ofNullable(item.getItemMeta().getPersistentDataContainer()
                .get(idKey, PersistentDataType.STRING));
    }

    @Override
    public Set<String> ids() {
        return catalog.get().items().keySet();
    }
}
