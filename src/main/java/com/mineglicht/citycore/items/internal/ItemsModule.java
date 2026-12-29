package com.mineglicht.citycore.items.internal;

import java.util.Set;
import java.util.logging.Logger;

import org.bukkit.Material;
import org.bukkit.plugin.Plugin;

import com.mineglicht.citycore.core.admin.AuditLog;
import com.mineglicht.citycore.core.command.CommandRegistry;
import com.mineglicht.citycore.core.config.ConfigManager;
import com.mineglicht.citycore.core.config.ReloadRegistry;
import com.mineglicht.citycore.core.message.MessageService;
import com.mineglicht.citycore.core.module.CityModule;
import com.mineglicht.citycore.core.service.ServiceRegistry;
import com.mineglicht.citycore.items.api.CustomItems;
import com.mineglicht.citycore.items.internal.commands.GiveCommand;

/**
 * Ítems personalizados (SYS-08, número provisional; paso 8.1): items.yml, CustomItems
 * para que otros módulos creen y reconozcan ítems, y /cc give. Solo depende de core.
 * items.yml se recarga con /cc reload.
 */
public class ItemsModule implements CityModule {

    public static final String ID = "items";

    private final ServiceRegistry services;
    private final Logger logger;
    private final Plugin plugin;

    // volatile: /cc reload lo cambia entero de una vez; quien crea ítems siempre ve un catálogo completo.
    private volatile ItemCatalog catalog;
    private ItemFactory factory;

    public ItemsModule(ServiceRegistry services, Logger logger, Plugin plugin) {
        this.services = services;
        this.logger = logger;
        this.plugin = plugin;
    }

    @Override
    public String getId() {
        return ID;
    }

    @Override
    public Set<String> getDependencies() {
        return Set.of();
    }

    /**
     * items.yml se lee ya aquí (si tiene un error, el plugin no arranca y la consola dice qué
     * clave falla) y CustomItems se registra antes de que arranque ningún módulo.
     */
    @Override
    public void onLoad() {
        ConfigManager config = new ConfigManager(plugin.getDataFolder().toPath().resolve(ItemCatalog.FILE),
                () -> plugin.getResource(ItemCatalog.FILE));
        config.load();
        catalog = read(config);
        services.get(ReloadRegistry.class).register(ItemCatalog.FILE, () -> {
            config.reload();
            catalog = read(config); // si falla, se queda el anterior
        });
        factory = new ItemFactory(plugin, () -> catalog);
        services.register(CustomItems.class, factory);
    }

    private static ItemCatalog read(ConfigManager config) {
        // getRoot: el archivo entero (ConfigManager solo da secciones por su clave).
        return ItemCatalog.read(config.getSection(ItemCatalog.SECTION).getRoot(), ItemsModule::itemExists);
    }

    /** Ítem de Minecraft por su nombre ("paper"). */
    private static boolean itemExists(String name) {
        Material material = Material.matchMaterial(name);
        return material != null && material.isItem() && !material.isAir();
    }

    @Override
    public void onEnable() {
        services.get(CommandRegistry.class).register(new GiveCommand(factory, plugin.getServer(),
                services.get(AuditLog.class), services.get(MessageService.class)));
        logger.info("Ítems personalizados: " + catalog.items().size() + " en " + ItemCatalog.FILE + ".");
    }

    @Override
    public void onDisable() {
        // Nada que guardar: los ítems viven en los inventarios.
    }
}
