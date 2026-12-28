package com.mineglicht.citycore.ability.internal;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;

import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

/**
 * Entidades que crean las habilidades (Invocación, Señuelos, Torreta...) y que
 * desaparecen solas.
 *
 * - Llevan una marca en su PDC y no se guardan con el chunk (setPersistent(false)).
 *   Si aun así aparece alguna marcada que no conocemos (por ejemplo, tras una caída),
 *   se borra al cargarse.
 * - Al morir no sueltan objetos ni experiencia (no se pueden granjear).
 * - Solo persiguen a los enemigos de quien las creó (la regla la da la habilidad).
 *
 * Hilo principal.
 */
public class TemporaryEntities implements Listener {

    private final Plugin plugin;
    private final NamespacedKey marker;
    /** Entidad viva → a quién puede perseguir. */
    private final Map<UUID, Predicate<Entity>> active = new HashMap<>();

    public TemporaryEntities(Plugin plugin) {
        this.plugin = plugin;
        this.marker = new NamespacedKey(plugin, "ability-temporary");
    }

    /**
     * Crea una entidad temporal.
     *
     * @param setup     para prepararla antes de que aparezca (equipo, vida...); puede ser null
     * @param isEnemy   a quién puede perseguir (si es un mob)
     */
    public <T extends Entity> T spawn(Location location, Class<T> type, Consumer<? super T> setup,
                                      long durationTicks, Predicate<Entity> isEnemy) {
        T entity = location.getWorld().spawn(location, type, e -> {
            e.getPersistentDataContainer().set(marker, PersistentDataType.BYTE, (byte) 1);
            e.setPersistent(false);
            if (setup != null) {
                setup.accept(e);
            }
        });
        active.put(entity.getUniqueId(), isEnemy);
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> remove(entity), Math.max(1, durationTicks));
        return entity;
    }

    public boolean isTemporary(Entity entity) {
        return entity.getPersistentDataContainer().has(marker, PersistentDataType.BYTE);
    }

    /** Al apagar: quita todas las que queden. */
    public void removeAll() {
        for (UUID id : List.copyOf(active.keySet())) {
            Entity entity = plugin.getServer().getEntity(id);
            if (entity != null) {
                entity.remove();
            }
        }
        active.clear();
    }

    private void remove(Entity entity) {
        active.remove(entity.getUniqueId());
        if (entity.isValid()) {
            entity.remove();
        }
    }

    @EventHandler
    public void onEntitiesLoad(EntitiesLoadEvent event) {
        for (Entity entity : event.getEntities()) {
            if (isTemporary(entity) && !active.containsKey(entity.getUniqueId())) {
                entity.remove();
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDeath(EntityDeathEvent event) {
        if (active.remove(event.getEntity().getUniqueId()) != null || isTemporary(event.getEntity())) {
            event.getDrops().clear();
            event.setDroppedExp(0);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTarget(EntityTargetLivingEntityEvent event) {
        Predicate<Entity> isEnemy = active.get(event.getEntity().getUniqueId());
        LivingEntity target = event.getTarget();
        if (isEnemy != null && target != null && !isEnemy.test(target)) {
            event.setCancelled(true);
        }
    }

}
