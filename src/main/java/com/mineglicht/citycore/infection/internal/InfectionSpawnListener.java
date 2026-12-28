package com.mineglicht.citycore.infection.internal;

import java.util.Optional;
import java.util.OptionalDouble;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;

import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;

import com.mineglicht.citycore.cities.territory.api.TerritoryService;
import com.mineglicht.citycore.infection.internal.ThreatCalculator.Threat;
import com.mineglicht.citycore.jp.api.JpService;

/**
 * Transforma apariciones naturales en infectados (11.1). No crea mobs: solo cambia los
 * que vanilla ya iba a crear.
 *
 * Este evento ocurre muchísimas veces, así que las comprobaciones van de la más barata a la
 * más cara y nunca se buscan entidades alrededor: se recorre la lista de jugadores del mundo.
 */
public class InfectionSpawnListener implements Listener {

    private final Supplier<InfectionSettings> settings;
    private final TerritoryService territories;
    private final JpService jp;
    private final TierApplier applier;

    public InfectionSpawnListener(Supplier<InfectionSettings> settings, TerritoryService territories, JpService jp,
                                  TierApplier applier) {
        this.settings = settings;
        this.territories = territories;
        this.jp = jp;
        this.applier = applier;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent event) {
        if (event.getSpawnReason() != CreatureSpawnEvent.SpawnReason.NATURAL) {
            return;
        }
        InfectionSettings values = settings.get();
        LivingEntity entity = event.getEntity();
        if (!values.mobs().contains(entity.getType())) {
            return;
        }
        Location at = event.getLocation();
        World world = at.getWorld();
        if (!values.worlds().contains(world.getName())) {
            return;
        }
        Player nearest = nearestPlayer(world, at, values.playerRadius());
        if (nearest == null) {
            return; // nadie cerca: sale normal
        }
        Optional<Threat> threat = threatAt(values, at, nearest);
        if (threat.isEmpty()) {
            return; // dentro de una ciudad
        }
        int tier = TierRoller.roll(values, threat.get().total(), ThreadLocalRandom.current()::nextDouble);
        if (tier > 0) {
            applier.apply(entity, tier);
        }
    }

    /**
     * Puntuación en ese punto para ese jugador; vacío si el punto está dentro de una ciudad
     * (allí nunca hay infectados). La usa también /cc infection threat.
     */
    public Optional<Threat> threatAt(InfectionSettings values, Location at, Player nearest) {
        String world = at.getWorld().getName();
        if (territories.getCityAt(world, at.getBlockX(), at.getBlockZ()).isPresent()) {
            return Optional.empty();
        }
        OptionalDouble distance = territories.distanceToNearestCity(world, at.getX(), at.getZ());
        int group = groupSize(at.getWorld(), nearest.getLocation(), values.groupRadius());
        return Optional.of(ThreatCalculator.score(values, distance, totalEarned(nearest), group));
    }

    /** JP ganados en total; 0 si no están cargados (no debería pasar con jugadores reales conectados). */
    private long totalEarned(Player player) {
        try {
            return jp.getTotalEarned(player.getUniqueId());
        } catch (IllegalStateException e) {
            return 0;
        }
    }

    /** El jugador más cercano dentro del radio (sin espectadores ni NPC de otros plugins), o null. */
    static Player nearestPlayer(World world, Location at, double radius) {
        Player best = null;
        double bestDistance = radius * radius;
        for (Player player : world.getPlayers()) {
            if (!counts(player)) {
                continue;
            }
            double distance = player.getLocation().distanceSquared(at);
            if (distance <= bestDistance) {
                best = player;
                bestDistance = distance;
            }
        }
        return best;
    }

    /** Jugador real y en juego: sin espectadores ni NPC (Citizens y otros marcan los suyos con "NPC"). */
    static boolean counts(Player player) {
        return player.getGameMode() != GameMode.SPECTATOR && !player.hasMetadata("NPC");
    }

    /** Jugadores (sin espectadores) a menos de radius del punto, contando al que está ahí. */
    static int groupSize(World world, Location around, double radius) {
        double max = radius * radius;
        int count = 0;
        for (Player player : world.getPlayers()) {
            if (counts(player) && player.getLocation().distanceSquared(around) <= max) {
                count++;
            }
        }
        return Math.max(1, count);
    }
}
