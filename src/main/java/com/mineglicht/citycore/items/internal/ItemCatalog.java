package com.mineglicht.citycore.items.internal;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.Predicate;
import java.util.regex.Pattern;

import org.bukkit.configuration.ConfigurationSection;

/**
 * Los ítems de items.yml, leídos y comprobados de una vez (al arrancar y en cada
 * /cc reload). Inmutable: /cc reload crea uno nuevo y lo cambia entero. Cualquier
 * error lanza IllegalStateException con la clave que falla.
 *
 * @param items id → definición, en orden alfabético
 */
public record ItemCatalog(Map<String, ItemDefinition> items) {

    /**
     * Un ítem.
     *
     * @param id       su id (minúsculas, números, _ y -)
     * @param material ítem base de Minecraft, como está en items.yml (por ejemplo "PAPER")
     * @param model    item_model del resource pack ("citycore:llave"), o null para el aspecto del ítem base
     * @param name     nombre en MiniMessage
     * @param lore     líneas de descripción en MiniMessage (puede estar vacía)
     */
    public record ItemDefinition(String id, String material, String model, String name, List<String> lore) {
    }

    static final String FILE = "items.yml";
    static final String SECTION = "items";

    /** Ids válidos: así sirven tal cual en custom:<id> (rewards.yml) y en las claves del PDC. */
    private static final Pattern ID = Pattern.compile("[a-z0-9_-]+");
    /** item_model: namespace:ruta, con las mismas letras que acepta Minecraft. */
    private static final Pattern MODEL = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");

    public ItemCatalog {
        items = Collections.unmodifiableMap(new TreeMap<>(items));
    }

    public Optional<ItemDefinition> get(String id) {
        return Optional.ofNullable(items.get(id));
    }

    /**
     * Lee items.yml entero.
     *
     * @param root           el archivo
     * @param materialExists si existe un ítem de Minecraft con ese nombre (en las pruebas, uno falso)
     */
    public static ItemCatalog read(ConfigurationSection root, Predicate<String> materialExists) {
        ConfigurationSection section = root.getConfigurationSection(SECTION);
        if (section == null) {
            throw error(SECTION, "falta la sección (puede estar vacía: items: {})");
        }
        Map<String, ItemDefinition> items = new TreeMap<>();
        for (String id : section.getKeys(false)) {
            String path = SECTION + "." + id;
            if (!ID.matcher(id).matches()) {
                throw error(path, "el id solo puede tener minúsculas sin tildes, números, _ y -");
            }
            ConfigurationSection item = section.getConfigurationSection(id);
            if (item == null) {
                throw error(path, "debe ser una sección con material, name y, si quieres, model y lore");
            }
            String material = item.getString("material");
            if (material == null || !materialExists.test(material.toLowerCase(Locale.ROOT))) {
                throw error(path + ".material", "debe ser un ítem de Minecraft (por ejemplo PAPER), no '"
                        + material + "'");
            }
            String model = item.getString("model");
            if (model != null && !MODEL.matcher(model).matches()) {
                throw error(path + ".model", "debe ser namespace:ruta en minúsculas (por ejemplo citycore:llave),"
                        + " no '" + model + "'");
            }
            String name = item.getString("name");
            if (name == null || name.isBlank()) {
                throw error(path + ".name", "falta el nombre");
            }
            List<String> lore = new ArrayList<>();
            if (item.contains("lore")) {
                if (!item.isList("lore")) {
                    throw error(path + ".lore", "debe ser una lista de líneas");
                }
                lore.addAll(item.getStringList("lore"));
            }
            items.put(id, new ItemDefinition(id, material, model, name, List.copyOf(lore)));
        }
        return new ItemCatalog(items);
    }

    private static IllegalStateException error(String path, String detail) {
        return new IllegalStateException("En '" + path + "' de " + FILE + ", " + detail + ".");
    }
}
