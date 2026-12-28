package com.mineglicht.citycore.infection.internal;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.plugin.Plugin;

import com.mineglicht.citycore.cities.territory.api.TerritoryService;
import com.mineglicht.citycore.infection.internal.InfectionSettings.Reinforcements;

/**
 * Hace aparecer los refuerzos y los vigila (11.2).
 *
 * - Aparecen alrededor de quien los llama, en un sitio válido (suelo sólido, espacio para
 *   pies y cabeza, chunk cargado) y nunca dentro de una ciudad.
 * - No se guardan con el chunk; si queda alguno marcado tras un reinicio, se borra al cargarse.
 * - Cada "check-every" se revisan: el que lleva "lost-target-time" sin objetivo, desaparece.
 *
 * Hilo principal.
 */
public class ReinforcementSpawner implements Listener {

    private final Plugin plugin;
    private final Supplier<InfectionSettings> settings;
    private final TerritoryService territories;
    private final TierApplier applier;
    private final ReinforcementPlanner planner;
    /** Refuerzo vivo → último momento (tick del servidor) en que tenía objetivo. */
    private final Map<UUID, Integer> active = new HashMap<>();

    public ReinforcementSpawner(Plugin plugin, Supplier<InfectionSettings> settings, TerritoryService territories,
                                TierApplier applier, ReinforcementPlanner planner) {
        this.plugin = plugin;
        this.settings = settings;
        this.territories = territories;
        this.applier = applier;
        this.planner = planner;
    }

    /** Primer combate de un infectado contra un jugador: tira el dado y, si toca, llama refuerzos. */
    public void call(LivingEntity caller, Player player) {
        Reinforcements values = settings.get().reinforcements();
        if (planner.onCooldown(player.getUniqueId())) {
            return;
        }
        ThreadLocalRandom random = ThreadLocalRandom.current();
        int wanted = ReinforcementPlanner.roll(values.calls().get(applier.tierOf(caller)), values.maxPerRoll(),
                random::nextDouble);
        if (wanted == 0) {
            return;
        }
        // Única búsqueda de entidades: una vez por infectado, en su primer combate.
        int count = ReinforcementPlanner.allowed(wanted, infectedNear(caller, values.nearbyRadius()),
                values.maxInfectedNearby());
        int spawned = 0;
        for (int i = 0; i < count; i++) {
            Location at = findSpot(caller.getLocation(), values, random);
            if (at != null) {
                spawn(caller, player, at, values);
                spawned++;
            }
        }
        if (spawned > 0) {
            planner.startCooldown(player.getUniqueId(), values.playerCooldown());
            caller.getWorld().playSound(caller.getLocation(), values.sound(), 1.0f, 1.0f);
        }
    }

    private int infectedNear(LivingEntity caller, double radius) {
        int count = 0;
        for (Entity entity : caller.getNearbyEntities(radius, radius, radius)) {
            if (applier.tierOf(entity) > 0 || applier.isReinforcement(entity)) {
                count++;
            }
        }
        return count;
    }

    private void spawn(LivingEntity caller, Player player, Location at, Reinforcements values) {
        Class<? extends LivingEntity> type = caller.getType().getEntityClass().asSubclass(LivingEntity.class);
        LivingEntity reinforcement = caller.getWorld().spawn(at, type, mob -> {
            applier.markReinforcement(mob);
            if (values.tier() > 0) {
                applier.apply(mob, values.tier());
            }
            mob.setPersistent(false); // no se guarda con el chunk
            if (mob instanceof Mob withAi) {
                withAi.setTarget(player);
            }
        });
        active.put(reinforcement.getUniqueId(), plugin.getServer().getCurrentTick());
    }

    /** Un sitio válido al azar entre min-distance y max-distance de "around", o null si no hay. */
    private Location findSpot(Location around, Reinforcements values, ThreadLocalRandom random) {
        World world = around.getWorld();
        for (int attempt = 0; attempt < values.spawnAttempts(); attempt++) {
            double angle = random.nextDouble(Math.PI * 2);
            double distance = values.minDistance() + random.nextDouble() * (values.maxDistance() - values.minDistance());
            int x = (int) Math.floor(around.getX() + Math.cos(angle) * distance);
            int z = (int) Math.floor(around.getZ() + Math.sin(angle) * distance);
            if (!world.isChunkLoaded(x >> 4, z >> 4)
                    || territories.getCityAt(world.getName(), x, z).isPresent()) {
                continue;
            }
            // De arriba abajo: el primer hueco de dos bloques libres con suelo sólido debajo.
            int baseY = around.getBlockY();
            for (int y = baseY + values.heightRange(); y >= baseY - values.heightRange(); y--) {
                Block feet = world.getBlockAt(x, y, z);
                if (feet.isPassable() && !feet.isLiquid() && feet.getRelative(0, 1, 0).isPassable()
                        && feet.getRelative(0, -1, 0).getType().isSolid()) {
                    return new Location(world, x + 0.5, y, z + 0.5);
                }
            }
        }
        return null;
    }

    /** Revisión periódica: quita los refuerzos que llevan demasiado sin objetivo. */
    public void check() {
        int now = plugin.getServer().getCurrentTick();
        long lostAfter = settings.get().reinforcements().lostTargetTime();
        active.entrySet().removeIf(entry -> {
            Entity entity = plugin.getServer().getEntity(entry.getKey());
            if (entity == null || !entity.isValid()) {
                return true; // murió o se descargó (no se guarda: ya no existe)
            }
            if (entity instanceof Mob mob && mob.getTarget() != null && mob.getTarget().isValid()
                    && !mob.getTarget().isDead()) {
                entry.setValue(now);
                return false;
            }
            if (now - entry.getValue() >= lostAfter) {
                entity.remove();
                return true;
            }
            return false;
        });
        planner.prune();
    }

    /** Al apagar: quita los refuerzos que queden. */
    public void removeAll() {
        for (UUID id : List.copyOf(active.keySet())) {
            Entity entity = plugin.getServer().getEntity(id);
            if (entity != null) {
                entity.remove();
            }
        }
        active.clear();
    }

    @EventHandler
    public void onEntitiesLoad(EntitiesLoadEvent event) {
        for (Entity entity : event.getEntities()) {
            if (applier.isReinforcement(entity) && !active.containsKey(entity.getUniqueId())) {
                entity.remove();
            }
        }
    }
}
