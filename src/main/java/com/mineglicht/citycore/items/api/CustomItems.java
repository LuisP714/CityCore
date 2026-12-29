package com.mineglicht.citycore.items.api;

import java.util.Optional;
import java.util.Set;

import org.bukkit.inventory.ItemStack;

/**
 * Ítems personalizados de items.yml (SYS-08, número provisional; paso 8.1).
 *
 * Cada ítem tiene un id (por ejemplo "llave_ciudad"), un ítem base de Minecraft,
 * su aspecto (item_model, del resource pack), nombre y lore. Se reconocen por una
 * marca en su PDC, nunca por el nombre. Qué hace cada ítem y cómo se consigue lo
 * programa el sistema que lo usa: este módulo solo los crea y los reconoce.
 *
 * Se obtiene del ServiceRegistry (registrado en onLoad) y se usa desde el hilo principal.
 */
public interface CustomItems {

    /**
     * Crea un ítem por su id.
     *
     * @param amount entre 1 y el tamaño máximo de pila del ítem base
     * @return el ítem, o vacío si no hay un ítem con ese id en items.yml
     * @throws IllegalArgumentException si amount está fuera de rango
     */
    Optional<ItemStack> create(String id, int amount);

    /** El id del ítem personalizado, o vacío si es un ítem normal (o null). */
    Optional<String> idOf(ItemStack item);

    /** Ids de todos los ítems de items.yml, en orden alfabético. */
    Set<String> ids();
}
