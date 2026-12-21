package com.mineglicht.citycore.citizenship.internal;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import com.mineglicht.citycore.cities.api.City;
import com.mineglicht.citycore.cities.api.CityLocation;
import com.mineglicht.citycore.cities.api.CityService;
import com.mineglicht.citycore.core.message.MessageService;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;

/**
 * GUI de selección de ciudad (paso 4.3): un inventario de cofre con un objeto por
 * ciudad (nombre, habitantes/capacidad, estado). Verde si acepta ciudadanos, rojo
 * si no. Al hacer clic se intenta entrar; si entra, se cierra y se le lleva al spawn.
 *
 * Mientras la tiene abierta (y en el instante en que se reabre) el jugador es
 * invulnerable: así nadie le ataca mientras elige. Cuándo se abre y se reabre lo
 * decide CitySelectionListener. Se usa desde el hilo principal.
 */
public class CitySelectionGui {

    /** Un cofre tiene filas de 9 casillas y como mucho 6 (forma del inventario de Minecraft). */
    private static final int ROW = 9;
    private static final int MAX_ROWS = 6;
    private static final Material AVAILABLE = Material.LIME_CONCRETE;
    private static final Material UNAVAILABLE = Material.RED_CONCRETE;

    /**
     * Marca el inventario como nuestro (así se distingue de cualquier otro cofre) y
     * recuerda qué ciudad hay en cada casilla.
     */
    static final class Holder implements InventoryHolder {
        private final List<UUID> cityBySlot = new ArrayList<>();
        private Inventory inventory;

        @Override
        public Inventory getInventory() {
            return inventory;
        }

        UUID cityAt(int slot) {
            return slot >= 0 && slot < cityBySlot.size() ? cityBySlot.get(slot) : null;
        }
    }

    private final CityService cities;
    private final CitizenshipServiceImpl citizenship;
    private final MessageService messages;
    private final Server server;
    /** Jugadores con la GUI abierta (o a punto de reabrirse): son invulnerables. */
    private final Set<UUID> selecting = new HashSet<>();

    public CitySelectionGui(CityService cities, CitizenshipServiceImpl citizenship, MessageService messages,
                            Server server) {
        this.cities = cities;
        this.citizenship = citizenship;
        this.messages = messages;
        this.server = server;
    }

    /** Abre la GUI, o la actualiza si ya la tenía abierta. */
    public void open(Player player) {
        selecting.add(player.getUniqueId());
        if (isOpen(player)) {
            refresh(player);
            return;
        }
        List<City> list = new ArrayList<>(cities.getCities());
        int rows = Math.min(MAX_ROWS, Math.max(1, (list.size() + ROW - 1) / ROW));
        Holder holder = new Holder();
        holder.inventory = server.createInventory(holder, rows * ROW, messages.get("selection.title"));
        fill(holder, list);
        player.openInventory(holder.inventory);
    }

    /** true si el jugador tiene esta GUI abierta ahora mismo. */
    public boolean isOpen(Player player) {
        return player.getOpenInventory().getTopInventory().getHolder() instanceof Holder;
    }

    /** true si es invulnerable por estar eligiendo ciudad. */
    public boolean isSelecting(UUID playerId) {
        return selecting.contains(playerId);
    }

    /** Ya no está eligiendo (cerró sin reapertura, eligió o se desconectó). */
    public void stopSelecting(UUID playerId) {
        selecting.remove(playerId);
    }

    /** Vuelve a dibujar las ciudades (cambió la capacidad, el estado o los habitantes). */
    public void refresh(Player player) {
        if (player.getOpenInventory().getTopInventory().getHolder() instanceof Holder holder) {
            fill(holder, new ArrayList<>(cities.getCities()));
        }
    }

    /** true si al menos una ciudad acepta ciudadanos ahora. */
    public boolean anyAvailable() {
        return cities.getCities().stream().anyMatch(city -> cities.canAcceptCitizens(city.id()));
    }

    /** Clic en una casilla de la GUI. */
    void click(Player player, Holder holder, int slot) {
        UUID cityId = holder.cityAt(slot);
        if (cityId == null) {
            return;
        }
        String name = cities.getCity(cityId).map(City::name).orElse("?");
        switch (citizenship.join(player.getUniqueId(), cityId, "selección")) {
            case OK -> {
                selecting.remove(player.getUniqueId());
                player.closeInventory();
                messages.send(player, "selection.joined", "city", name);
                teleportToSpawn(player, cityId, name);
            }
            case CITY_FULL -> {
                messages.send(player, "selection.full", "city", name);
                refresh(player);
            }
            case CITY_NOT_ACCEPTING -> {
                messages.send(player, "selection.not-accepting", "city", name);
                refresh(player);
            }
            case CITY_NOT_FOUND -> refresh(player); // se eliminó mientras miraba la GUI
            case ALREADY_CITIZEN -> {
                // Un administrador le asignó ciudad mientras tenía la GUI abierta.
                selecting.remove(player.getUniqueId());
                player.closeInventory();
            }
        }
    }

    /**
     * Lleva al jugador al spawn de la ciudad. Si el mundo del spawn no existe, se lo dice
     * al jugador y devuelve false. También lo usa CitizenCommand al asignar ciudad.
     */
    public boolean teleportToSpawn(Player player, UUID cityId, String name) {
        CityLocation spawn = cities.getCity(cityId).map(City::spawn).orElse(null);
        World world = spawn == null ? null : server.getWorld(spawn.world());
        if (world == null) {
            messages.send(player, "selection.teleport-failed", "city", name);
            return false;
        }
        player.teleportAsync(new Location(world, spawn.x(), spawn.y(), spawn.z(), spawn.yaw(), spawn.pitch()));
        return true;
    }

    private void fill(Holder holder, List<City> list) {
        holder.inventory.clear();
        holder.cityBySlot.clear();
        int slots = holder.inventory.getSize();
        for (City city : list) {
            if (holder.cityBySlot.size() >= slots) {
                break; // más ciudades que casillas: no pasa con cities.max-cities de Alpha
            }
            holder.inventory.setItem(holder.cityBySlot.size(), icon(city));
            holder.cityBySlot.add(city.id());
        }
    }

    private ItemStack icon(City city) {
        boolean available = cities.canAcceptCitizens(city.id());
        ItemStack item = new ItemStack(available ? AVAILABLE : UNAVAILABLE);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(plain(messages.get("selection.item.name", "city", city.name())));
        List<Component> lore = new ArrayList<>();
        lore.add(plain(messages.get("selection.item.citizens", "citizens", cities.countCitizens(city.id()),
                "capacity", cities.getCapacity())));
        lore.add(plain(messages.get("selection.item.state", "state", stateName(city))));
        lore.add(plain(available ? messages.get("selection.item.available")
                : messages.get("selection.item.unavailable")));
        meta.lore(lore);
        item.setItemMeta(meta);
        return item;
    }

    /** Estado para mostrar: state.active, state.at-war... (mismas claves que /cc info). */
    private Component stateName(City city) {
        if (city.pendingDeletion()) {
            return messages.get("state.deleting");
        }
        return messages.get("state." + city.state().name().toLowerCase(Locale.ROOT).replace('_', '-'));
    }

    /** Minecraft pone en cursiva los nombres y descripciones de los objetos; aquí no. */
    private static Component plain(Component text) {
        return text.decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }
}
