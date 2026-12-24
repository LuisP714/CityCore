package com.mineglicht.citycore.citizenship.internal;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.bukkit.entity.Player;
import org.bukkit.permissions.PermissionAttachment;
import org.bukkit.plugin.Plugin;

import com.mineglicht.citycore.citizenship.api.CitizenshipService;

/**
 * Quién tiene restricciones por no tener ciudad (paso 4.2).
 *
 * Dos grupos distintos:
 * - Fase inicial: nunca tuvo ciudad. Sin Nether ni End y sin minar hondo (InitialPhaseListener).
 * - Sin ciudad: no la tiene ahora (fase inicial, o la perdió). No puede crear regiones
 *   de Residence. Se hace quitándole el permiso de Residence "residence.create" con un
 *   PermissionAttachment de Bukkit: así no hace falta tocar la API de Residence ni el
 *   adaptador de la región, y si Residence no está instalado no pasa nada.
 *
 * El permiso citycore.admin.initialphase.bypass libra de todo esto (nadie lo tiene por defecto).
 * Se usa desde el hilo principal.
 */
public class InitialPhaseManager {

    public static final String BYPASS_PERMISSION = "citycore.admin.initialphase.bypass";
    /** Permiso de Residence para crear residencias. */
    static final String RESIDENCE_CREATE = "residence.create";

    private final CitizenshipService citizenship;
    private final Plugin plugin;
    /** Jugadores conectados a los que se les quitó residence.create. */
    private final Map<UUID, PermissionAttachment> attachments = new HashMap<>();

    public InitialPhaseManager(CitizenshipService citizenship, Plugin plugin) {
        this.citizenship = citizenship;
        this.plugin = plugin;
    }

    /** true si el jugador nunca ha tenido ciudad. */
    public boolean isInInitialPhase(UUID playerId) {
        return !citizenship.hasHadCity(playerId);
    }

    /** true si se le aplican las restricciones de la fase inicial (está en ella y no tiene el bypass). */
    public boolean isRestricted(Player player) {
        return isInInitialPhase(player.getUniqueId()) && !player.hasPermission(BYPASS_PERMISSION);
    }

    /**
     * Pone o quita el bloqueo de crear regiones según tenga ciudad o no. Se llama al
     * conectarse y cada vez que entra en una ciudad o la pierde.
     */
    public void refreshRegionPermission(Player player) {
        boolean blocked = citizenship.getCityOf(player.getUniqueId()).isEmpty()
                && !player.hasPermission(BYPASS_PERMISSION);
        PermissionAttachment current = attachments.get(player.getUniqueId());
        if (blocked && current == null) {
            attachments.put(player.getUniqueId(), player.addAttachment(plugin, RESIDENCE_CREATE, false));
        } else if (!blocked && current != null) {
            player.removeAttachment(current);
            attachments.remove(player.getUniqueId());
        }
    }

    /** Al desconectarse: Bukkit descarta sus permisos con el jugador; aquí solo se olvida. */
    public void forget(UUID playerId) {
        attachments.remove(playerId);
    }

    /** Al apagar el plugin: devuelve el permiso a los conectados (por si el plugin se recarga). */
    public void releaseAll(Iterable<? extends Player> online) {
        for (Player player : online) {
            PermissionAttachment attachment = attachments.remove(player.getUniqueId());
            if (attachment != null) {
                player.removeAttachment(attachment);
            }
        }
        attachments.clear();
    }
}
