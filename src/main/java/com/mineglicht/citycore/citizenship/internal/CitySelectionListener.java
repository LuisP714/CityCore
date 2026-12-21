package com.mineglicht.citycore.citizenship.internal;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.plugin.Plugin;

import com.mineglicht.citycore.cities.api.events.CityCreated;
import com.mineglicht.citycore.cities.api.events.CityDeleted;
import com.mineglicht.citycore.cities.api.events.CityStateChanged;
import com.mineglicht.citycore.citizenship.api.events.CitizenJoined;
import com.mineglicht.citycore.citizenship.api.events.CitizenRemoved;
import com.mineglicht.citycore.core.message.MessageService;
import com.mineglicht.citycore.jp.api.events.JpChanged;

/**
 * Cuándo se abre la GUI de selección de ciudad (paso 4.3):
 * 1. Al conectarse, si puede elegir. Así, si se desconecta antes de elegir (salir,
 *    Alt+F4, caída de la conexión), al volver se le abre otra vez.
 * 2. Cuando su saldo de JP llega al requisito estando conectado.
 * 3. Si la cierra, se reabre un tick después (Bukkit no deja abrir un inventario
 *    dentro del evento de cierre). Excepción: si ninguna ciudad acepta ciudadanos,
 *    se le deja cerrarla para que pueda seguir jugando mientras espera.
 * 4. Al reaparecer tras morir.
 * 5. Cuando puede haber una plaza libre (alguien sale de una ciudad, una ciudad
 *    cambia de estado o se crea), a quien esperaba sin la GUI abierta.
 *
 * Quien tiene citycore.admin.initialphase.bypass no la recibe automáticamente.
 * Mientras elige, el jugador no recibe daño (CitySelectionGui.isSelecting).
 */
public class CitySelectionListener implements Listener {

    private final CitySelectionGui gui;
    private final JoinRequirementValidator validator;
    private final MessageService messages;
    private final Plugin plugin;

    public CitySelectionListener(CitySelectionGui gui, JoinRequirementValidator validator,
                                 MessageService messages, Plugin plugin) {
        this.gui = gui;
        this.validator = validator;
        this.messages = messages;
        this.plugin = plugin;
    }

    /** true si al jugador hay que ofrecerle la GUI. */
    private boolean shouldOffer(Player player) {
        return !player.hasPermission(InitialPhaseManager.BYPASS_PERMISSION)
                && validator.canSelect(player.getUniqueId());
    }

    /** Ejecuta en el siguiente tick, en el hilo principal. */
    private void later(Runnable task) {
        plugin.getServer().getScheduler().runTask(plugin, task);
    }

    // ---------- Abrir ----------

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        offerLater(event.getPlayer());
    }

    /**
     * Abre la GUI en el siguiente tick si el jugador puede elegir. Un tick después porque
     * durante el evento de entrada el cliente aún no está listo para un inventario.
     * También lo usa el módulo al arrancar, para los jugadores ya conectados.
     */
    public void offerLater(Player player) {
        later(() -> {
            if (player.isOnline() && shouldOffer(player)) {
                gui.open(player);
            }
        });
    }

    @EventHandler
    public void onJpChanged(JpChanged event) {
        if (event.getNewBalance() <= event.getOldBalance()) {
            return;
        }
        Player player = plugin.getServer().getPlayer(event.getPlayerId());
        if (player == null || !validator.tryUnlock(player.getUniqueId())) {
            return;
        }
        if (!player.hasPermission(InitialPhaseManager.BYPASS_PERMISSION)) {
            messages.send(player, "selection.unlocked");
            offerLater(player);
        }
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        offerLater(event.getPlayer());
    }

    // ---------- Usar y cerrar ----------

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof CitySelectionGui.Holder holder)) {
            return;
        }
        event.setCancelled(true); // nadie saca ni mete objetos en la GUI
        if (event.getWhoClicked() instanceof Player player
                && event.getClickedInventory() == event.getView().getTopInventory()) {
            gui.click(player, holder, event.getSlot());
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof CitySelectionGui.Holder) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder() instanceof CitySelectionGui.Holder)
                || !(event.getPlayer() instanceof Player player)) {
            return;
        }
        if (event.getReason() == InventoryCloseEvent.Reason.DISCONNECT) {
            gui.stopSelecting(player.getUniqueId()); // se reabrirá al volver a conectarse
            return;
        }
        if (event.getReason() == InventoryCloseEvent.Reason.DEATH) {
            gui.stopSelecting(player.getUniqueId()); // se reabrirá al reaparecer
            return;
        }
        // Sigue siendo invulnerable durante este tick hasta que se reabra (o se decida no hacerlo).
        later(() -> {
            if (!player.isOnline() || gui.isOpen(player)) {
                return;
            }
            boolean offer = shouldOffer(player);
            if (offer && gui.anyAvailable()) {
                gui.open(player);
                return;
            }
            gui.stopSelecting(player.getUniqueId());
            if (offer) {
                messages.send(player, "selection.waiting");
            }
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        gui.stopSelecting(event.getPlayer().getUniqueId());
    }

    // ---------- Invulnerable mientras elige ----------

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof Player player && gui.isSelecting(player.getUniqueId())) {
            event.setCancelled(true);
        }
    }

    // ---------- Cambios en las ciudades: actualizar la GUI o abrirla a quien esperaba ----------

    @EventHandler
    public void onCitizenJoined(CitizenJoined event) {
        later(this::updateAll);
    }

    @EventHandler
    public void onCitizenRemoved(CitizenRemoved event) {
        later(this::updateAll);
    }

    @EventHandler
    public void onCityStateChanged(CityStateChanged event) {
        later(this::updateAll);
    }

    @EventHandler
    public void onCityCreated(CityCreated event) {
        later(this::updateAll);
    }

    @EventHandler
    public void onCityDeleted(CityDeleted event) {
        later(this::updateAll);
    }

    /**
     * A quien tiene la GUI abierta se le actualiza (o se le cierra si ya no puede elegir:
     * por ejemplo, un administrador le asignó ciudad); a quien esperaba sin ella, se le
     * abre si ya hay plaza.
     */
    private void updateAll() {
        boolean available = gui.anyAvailable();
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            if (gui.isOpen(player)) {
                if (shouldOffer(player)) {
                    gui.refresh(player);
                } else {
                    gui.stopSelecting(player.getUniqueId());
                    player.closeInventory();
                }
            } else if (available && shouldOffer(player)) {
                gui.open(player);
            }
        }
    }
}
