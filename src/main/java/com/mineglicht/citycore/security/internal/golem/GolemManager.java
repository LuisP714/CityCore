package com.mineglicht.citycore.security.internal.golem;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.DoubleSupplier;
import java.util.function.IntSupplier;
import java.util.logging.Logger;

import org.bukkit.Location;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.world.EntitiesLoadEvent;

import com.mineglicht.citycore.cities.api.City;
import com.mineglicht.citycore.cities.api.CityLocation;
import com.mineglicht.citycore.cities.api.CityService;
import com.mineglicht.citycore.cities.api.events.CityCreated;
import com.mineglicht.citycore.core.storage.AsyncSaver;
import com.mineglicht.citycore.core.storage.DatabaseProvider.SqlAction;
import com.mineglicht.citycore.security.internal.golem.GolemRepository.Key;
import com.mineglicht.citycore.security.internal.golem.GolemRepository.Row;

/**
 * Los Gólems de cada ciudad (paso 5.2). Todo en el hilo principal.
 *
 * - Se crean los que falten al crear una ciudad y al arrancar (nunca se borran los que sobran).
 * - Correa: cada segundo, el que esté lejos de su sitio vuelve a él (solo los de chunks cargados).
 * - Solo reciben daño de jugadores; el resto (mobs, lava, caídas...) se cancela.
 * - Si uno muere, reaparece en su sitio, salvo que el asedio lo retenga (setRespawnHold, paso 5.4).
 * - Un Gólem marcado que no es el que apunta su fila (de una ciudad eliminada, o un
 *   duplicado) se borra cuando se carga su chunk.
 *
 * Los datos viven en memoria y el AsyncSaver guarda las filas que cambian.
 */
public class GolemManager implements Listener, AsyncSaver.SaveParticipant {

    private final GolemRepository repository;
    private final GolemFactory factory;
    private final CityService cities;
    private final Server server;
    private final Logger logger;
    private final IntSupplier secondaryCount;
    private final DoubleSupplier secondaryRadius;
    private final DoubleSupplier leashRadius;

    private final Map<Key, Row> golems = new HashMap<>();
    /** Entidad actual → su Gólem, para reconocerlo rápido en los eventos. */
    private final Map<UUID, Key> byEntity = new HashMap<>();
    private final Set<Key> dirty = new LinkedHashSet<>();
    private Set<Key> lastSnapshot = Set.of();
    /** Gólems que no pudieron aparecer y ya se avisó en la consola (para no repetirlo cada segundo). */
    private final Set<Key> warned = new HashSet<>();
    /** A quién avisar cuando muere un Gólem: (ciudad, número). */
    private BiConsumer<UUID, Integer> deathListener = (cityId, slot) -> { };
    /** Si devuelve true para (ciudad, número), ese Gólem muerto espera para reaparecer. */
    private BiPredicate<UUID, Integer> respawnHold = (cityId, slot) -> false;

    /**
     * @param factory y server solo se usan con el servidor en marcha (en las pruebas pueden ser null)
     */
    public GolemManager(GolemRepository repository, GolemFactory factory, CityService cities, Server server,
                        Logger logger, IntSupplier secondaryCount, DoubleSupplier secondaryRadius,
                        DoubleSupplier leashRadius) {
        this.repository = repository;
        this.factory = factory;
        this.cities = cities;
        this.server = server;
        this.logger = logger;
        this.secondaryCount = secondaryCount;
        this.secondaryRadius = secondaryRadius;
        this.leashRadius = leashRadius;
    }

    /** Carga las filas guardadas (al arrancar). */
    public void load(List<Row> rows) {
        for (Row row : rows) {
            golems.put(row.key(), row);
            if (row.entityId() != null) {
                byEntity.put(row.entityId(), row.key());
            }
        }
    }

    /** Quién recibe el aviso de que murió un Gólem (el asedio, paso 5.4). */
    public void setDeathListener(BiConsumer<UUID, Integer> listener) {
        this.deathListener = listener;
    }

    /** Qué Gólems muertos deben esperar para reaparecer (mientras dura un asedio, paso 5.4). */
    public void setRespawnHold(BiPredicate<UUID, Integer> hold) {
        this.respawnHold = hold;
    }

    // ---------------------------------------------------------------- consultas

    /** Números de los Gólems que tiene una ciudad (vivos o pendientes de reaparecer). */
    public Set<Integer> slotsOf(UUID cityId) {
        Set<Integer> slots = new TreeSet<>();
        for (Key key : golems.keySet()) {
            if (key.cityId().equals(cityId)) {
                slots.add(key.slot());
            }
        }
        return slots;
    }

    public int count(UUID cityId) {
        return slotsOf(cityId).size();
    }

    public Optional<Row> get(UUID cityId, int slot) {
        return Optional.ofNullable(golems.get(new Key(cityId, slot)));
    }

    /** De qué ciudad es y qué número tiene el Gólem que representa esa entidad (vacío si no es uno de los nuestros). */
    public Optional<Key> golemOf(UUID entityId) {
        return Optional.ofNullable(byEntity.get(entityId));
    }

    /** Números que faltan: el principal (0) y los secundarios del 1 a {@code secondaryCount}. */
    static List<Integer> missingSlots(Set<Integer> existing, int secondaryCount) {
        List<Integer> missing = new ArrayList<>();
        for (int slot = GolemFactory.MAIN_SLOT; slot <= secondaryCount; slot++) {
            if (!existing.contains(slot)) {
                missing.add(slot);
            }
        }
        return missing;
    }

    // ---------------------------------------------------------------- cambios

    /** Guarda (o reemplaza) la fila de un Gólem y la marca para guardar. */
    void set(Row row) {
        Row old = golems.put(row.key(), row);
        if (old != null && old.entityId() != null) {
            byEntity.remove(old.entityId());
        }
        if (row.entityId() != null) {
            byEntity.put(row.entityId(), row.key());
        }
        dirty.add(row.key());
    }

    /**
     * Olvida todos los Gólems de una ciudad (al eliminarla) y marca sus filas para borrar.
     *
     * @return las entidades que había que quitar del mundo
     */
    public List<UUID> forgetCity(UUID cityId) {
        List<UUID> entities = new ArrayList<>();
        for (Key key : new ArrayList<>(golems.keySet())) {
            if (!key.cityId().equals(cityId)) {
                continue;
            }
            Row row = golems.remove(key);
            if (row.entityId() != null) {
                byEntity.remove(row.entityId());
                entities.add(row.entityId());
            }
            warned.remove(key);
            dirty.add(key);
        }
        return entities;
    }

    // ---------------------------------------------------------------- mundo (solo con el servidor en marcha)

    /** Crea los Gólems que le falten a una ciudad: el principal en el spawn y los secundarios en círculo. */
    public void ensureGolems(City city) {
        if (city.pendingDeletion()) {
            return;
        }
        CityLocation spawn = city.spawn();
        World world = server.getWorld(spawn.world());
        if (world == null) {
            logger.warning("No se pueden crear los Gólems de " + city.name() + ": el mundo '" + spawn.world()
                    + "' no está cargado.");
            return;
        }
        int count = secondaryCount.getAsInt();
        List<Integer> missing = missingSlots(slotsOf(city.id()), count);
        if (missing.isEmpty()) {
            return;
        }
        List<GolemFactory.Point> ring = GolemFactory.ring(spawn.x(), spawn.z(), count, secondaryRadius.getAsDouble());
        for (int slot : missing) {
            CityLocation home;
            if (slot == GolemFactory.MAIN_SLOT) {
                home = new CityLocation(spawn.world(), spawn.x(), spawn.y(), spawn.z(), 0, 0);
            } else {
                // Sobre el suelo, en el centro del bloque.
                GolemFactory.Point point = ring.get(slot - 1);
                int bx = (int) Math.floor(point.x());
                int bz = (int) Math.floor(point.z());
                home = new CityLocation(spawn.world(), bx + 0.5, world.getHighestBlockYAt(bx, bz) + 1, bz + 0.5, 0, 0);
            }
            spawnAt(new Row(city.id(), slot, null, home), city.name());
        }
        logger.info("Gólems creados en " + city.name() + ": " + missing.size() + ".");
    }

    /** Crea la entidad de un Gólem en su sitio y apunta su id (null si no pudo aparecer). */
    private void spawnAt(Row row, String cityName) {
        World world = server.getWorld(row.home().world());
        Optional<LivingEntity> entity = world == null ? Optional.empty()
                : factory.spawn(row.cityId(), cityName, row.slot(), toLocation(world, row.home()));
        if (entity.isPresent()) {
            set(row.withEntity(entity.get().getUniqueId()));
            warned.remove(row.key());
        } else {
            set(row.withEntity(null)); // se reintentará cada segundo
            if (warned.add(row.key())) {
                logger.warning("No se pudo crear el Gólem " + row.slot() + " de " + cityName + " en "
                        + row.home().describe() + " (¿otro plugin impide que aparezcan criaturas ahí?).");
            }
        }
    }

    /**
     * Cura del todo a los Gólems vivos y cargados de una ciudad (al restaurar sus defensas,
     * paso 5.6). Los muertos ya reaparecen solos cuando nada los retiene.
     */
    public void healAll(UUID cityId) {
        for (Row row : golems.values()) {
            if (!row.cityId().equals(cityId) || row.entityId() == null) {
                continue;
            }
            if (server.getEntity(row.entityId()) instanceof LivingEntity living && living.isValid()) {
                AttributeInstance maxHealth = living.getAttribute(Attribute.MAX_HEALTH);
                if (maxHealth != null) {
                    living.setHealth(maxHealth.getValue());
                }
            }
        }
    }

    /** Al arrancar: revisa los Gólems de los chunks que ya están cargados. */
    public void scanLoaded() {
        for (World world : server.getWorlds()) {
            for (LivingEntity entity : world.getLivingEntities()) {
                checkLoaded(entity);
            }
        }
    }

    /**
     * Cada segundo: la correa de los Gólems cargados y reponer los que falten.
     * Solo mira chunks que ya están cargados: nunca carga uno para esto.
     */
    public void tick() {
        double radius = leashRadius.getAsDouble();
        for (Row row : new ArrayList<>(golems.values())) {
            World world = server.getWorld(row.home().world());
            if (world == null) {
                continue;
            }
            Entity entity = row.entityId() == null ? null : server.getEntity(row.entityId());
            if (entity != null && entity.isValid()) {
                Location home = toLocation(world, row.home());
                if (entity.getWorld() != world || entity.getLocation().distanceSquared(home) > radius * radius) {
                    entity.teleport(home);
                }
                continue;
            }
            // Muerto, o no está aunque su chunk ya cargó sus entidades: se repone. Si en
            // realidad estaba en otro chunk sin cargar, al cargarse se borra como duplicado.
            if (!respawnHold.test(row.cityId(), row.slot()) && homeEntitiesLoaded(world, row.home())) {
                cities.getCity(row.cityId())
                        .filter(city -> !city.pendingDeletion())
                        .ifPresent(city -> spawnAt(row, city.name()));
            }
        }
    }

    private static boolean homeEntitiesLoaded(World world, CityLocation home) {
        int chunkX = (int) Math.floor(home.x()) >> 4;
        int chunkZ = (int) Math.floor(home.z()) >> 4;
        return world.isChunkLoaded(chunkX, chunkZ) && world.getChunkAt(chunkX, chunkZ).isEntitiesLoaded();
    }

    private static Location toLocation(World world, CityLocation position) {
        return new Location(world, position.x(), position.y(), position.z());
    }

    /** Borra un Gólem marcado que no es el que apunta su fila (ciudad eliminada o duplicado). */
    private void checkLoaded(Entity entity) {
        Optional<GolemFactory.Tag> tag = factory.tagOf(entity);
        if (tag.isEmpty()) {
            return;
        }
        Row row = golems.get(new Key(tag.get().cityId(), tag.get().slot()));
        if (row == null || !entity.getUniqueId().equals(row.entityId())) {
            entity.remove();
        }
    }

    // ---------------------------------------------------------------- eventos

    @EventHandler(priority = EventPriority.MONITOR)
    public void onCityCreated(CityCreated event) {
        ensureGolems(event.getCity());
    }

    @EventHandler
    public void onEntitiesLoad(EntitiesLoadEvent event) {
        for (Entity entity : event.getEntities()) {
            checkLoaded(entity);
        }
    }

    /**
     * Solo los jugadores dañan a los Gólems (también con proyectiles o explosiones que
     * provocaron). /kill de un admin y caer al vacío sí cuentan, para no dejarlos atascados.
     */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (!byEntity.containsKey(event.getEntity().getUniqueId())) {
            return;
        }
        EntityDamageEvent.DamageCause cause = event.getCause();
        if (cause == EntityDamageEvent.DamageCause.KILL || cause == EntityDamageEvent.DamageCause.VOID) {
            return;
        }
        if (!(event.getDamageSource().getCausingEntity() instanceof Player)) {
            event.setCancelled(true);
        }
    }

    /** Al morir no suelta nada y queda pendiente de reaparecer; se avisa al asedio. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDeath(EntityDeathEvent event) {
        Key key = byEntity.get(event.getEntity().getUniqueId());
        if (key == null) {
            return;
        }
        event.getDrops().clear();
        event.setDroppedExp(0);
        set(golems.get(key).withEntity(null));
        deathListener.accept(key.cityId(), key.slot());
    }

    // ---------------------------------------------------------------- guardado

    @Override
    public SqlAction snapshot() {
        if (dirty.isEmpty()) {
            return null;
        }
        List<Row> upserts = new ArrayList<>();
        List<Key> deletes = new ArrayList<>();
        for (Key key : dirty) {
            Row row = golems.get(key);
            if (row != null) {
                upserts.add(row);
            } else {
                deletes.add(key);
            }
        }
        lastSnapshot = new LinkedHashSet<>(dirty);
        dirty.clear();
        return connection -> {
            repository.saveAll(connection, upserts);
            repository.deleteAll(connection, deletes);
        };
    }

    @Override
    public void onSaveFailed() {
        // Se vuelve a marcar: el siguiente guardado lee el estado actual de cada uno.
        dirty.addAll(lastSnapshot);
    }
}
