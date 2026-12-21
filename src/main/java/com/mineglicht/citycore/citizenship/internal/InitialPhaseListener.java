package com.mineglicht.citycore.citizenship.internal;

import java.util.UUID;
import java.util.function.IntSupplier;

import org.bukkit.Location;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerPortalEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.world.ChunkLoadEvent;

import com.mineglicht.citycore.citizenship.api.events.CitizenJoined;
import com.mineglicht.citycore.citizenship.api.events.CitizenRemoved;
import com.mineglicht.citycore.core.message.MessageService;

/**
 * Restricciones de la fase inicial (paso 4.2):
 * - Sin Nether ni End: se cancela cualquier viaje a esas dimensiones desde otro mundo
 *   (portales y también teletransportes, para que /tpa o /tp no se las salten).
 *   Quien ya estaba allí (por ejemplo, antes de instalar el plugin) no se expulsa;
 *   solo no puede volver a entrar.
 * - Sin minar a más de citizenship.initial-phase.max-depth bloques bajo el terreno
 *   natural. Solo en mundos normales: en el Nether la "superficie" es el techo de bedrock.
 * - Sin crear regiones de Residence (también quien perdió su ciudad): ver InitialPhaseManager.
 *
 * Los avisos van a la barra de acción: un portal puede reintentar el viaje muchas veces
 * seguidas y así no se llena el chat.
 */
public class InitialPhaseListener implements Listener {

    private final InitialPhaseManager phase;
    private final NaturalTerrainHeight terrain;
    private final IntSupplier maxDepth;
    private final MessageService messages;
    private final Server server;

    /** @param maxDepth citizenship.initial-phase.max-depth, leído en cada uso (cambia con /cc reload) */
    public InitialPhaseListener(InitialPhaseManager phase, NaturalTerrainHeight terrain, IntSupplier maxDepth,
                                MessageService messages, Server server) {
        this.phase = phase;
        this.terrain = terrain;
        this.maxDepth = maxDepth;
        this.messages = messages;
        this.server = server;
    }

    // ---------- Nether y End ----------

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPortal(PlayerPortalEvent event) {
        // PlayerPortalEvent tiene su propia lista de listeners: no llega a onTeleport.
        checkTravel(event);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        checkTravel(event);
    }

    private void checkTravel(PlayerTeleportEvent event) {
        Location to = event.getTo();
        World destination = to.getWorld();
        if (destination == null || destination.equals(event.getFrom().getWorld())) {
            return; // dentro del mismo mundo (perlas de ender, etc.): no es cambiar de dimensión
        }
        World.Environment environment = destination.getEnvironment();
        if (environment != World.Environment.NETHER && environment != World.Environment.THE_END) {
            return;
        }
        Player player = event.getPlayer();
        if (phase.isRestricted(player)) {
            event.setCancelled(true);
            messages.actionBar(player, "initial-phase.nether-end");
        }
    }

    // ---------- Profundidad ----------

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Block block = event.getBlock();
        if (block.getWorld().getEnvironment() != World.Environment.NORMAL) {
            return;
        }
        Player player = event.getPlayer();
        if (!phase.isRestricted(player)) {
            return; // primero esto: la altura natural solo se consulta para jugadores en fase inicial
        }
        int depth = maxDepth.getAsInt();
        if (NaturalTerrainHeight.isTooDeep(block.getY(), terrain.heightAt(block), depth)) {
            event.setCancelled(true);
            messages.actionBar(player, "initial-phase.too-deep", "depth", depth);
        }
    }

    /** Chunk recién generado: se apunta su superficie ahora, antes de que nadie construya o cave. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onChunkLoad(ChunkLoadEvent event) {
        if (event.isNewChunk() && event.getWorld().getEnvironment() == World.Environment.NORMAL) {
            terrain.recordIfMissing(event.getChunk());
        }
    }

    // ---------- Permiso de crear regiones (Residence) ----------

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        phase.refreshRegionPermission(event.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        phase.forget(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onCitizenJoined(CitizenJoined event) {
        refresh(event.getPlayerId());
    }

    @EventHandler
    public void onCitizenRemoved(CitizenRemoved event) {
        refresh(event.getPlayerId());
    }

    private void refresh(UUID playerId) {
        Player player = server.getPlayer(playerId);
        if (player != null) {
            phase.refreshRegionPermission(player); // si no está conectado, se hará al entrar
        }
    }
}
