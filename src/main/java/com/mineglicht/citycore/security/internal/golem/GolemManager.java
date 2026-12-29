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
import java.util.function.Function;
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
 * - Se crean los que falten al crear una ciudad y al arrancar (nunca se borran los que sobran,
 *   salvo si un admin baja el nivel del Gólem: applyLevel).
 * - La vida y el número de secundarios dependen del nivel del Gólem de cada ciudad (paso 9.1).
 *   Un Gólem con la vida máxima de otro nivel se ajusta en proporción al cambiar de nivel
 *   o al cargarse su chunk.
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
    /** Valores del nivel actual del Gólem de cada ciudad (vida y secundarios). */
    private final Function<UUID, GolemLevels.Stats> stats;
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
     * @param stats   valores del nivel actual del Gólem de una ciudad (GolemLevelManager.stats)
     */
    public GolemManager(GolemRepository repository, GolemFactory factory, CityService cities, Server server,
                        Logger logger, Function<UUID, GolemLevels.Stats> stats, DoubleSupplier secondaryRadius,
                        DoubleSupplier leashRadius) {
        this.repository = repository;
        this.factory = factory;
        this.cities = cities;
        this.server = server;
        this.logger = logger;
        this.stats = stats;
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
        int count = stats.apply(city.id()).secondaryCount();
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
                : factory.spawn(row.cityId(), cityName, row.slot(), toLocation(world, row.home()),
                        stats.apply(row.cityId()).health(row.slot()));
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

    // ---------------------------------------------------------------- comandos de administración (paso 5.7)

    /** Estado de un Gólem para /cc golems. */
    public enum GolemState {
        /** Vivo y en un chunk cargado. */
        ALIVE,
        /** Tiene entidad, pero su chunk no está cargado (no se puede ver su vida). */
        UNLOADED,
        /** Muerto o sin entidad: esperando para reaparecer. */
        DEAD
    }

    /** Una línea de /cc golems. La vida solo tiene sentido en ALIVE. */
    public record GolemInfo(int slot, GolemState state, double health, double maxHealth, CityLocation home) {
    }

    /** Los Gólems de una ciudad, por número (0 = principal). */
    public List<GolemInfo> describe(UUID cityId) {
        List<GolemInfo> result = new ArrayList<>();
        for (int slot : slotsOf(cityId)) {
            Row row = golems.get(new Key(cityId, slot));
            Entity entity = row.entityId() == null ? null : server.getEntity(row.entityId());
            if (entity instanceof LivingEntity living && living.isValid()) {
                AttributeInstance maxHealth = living.getAttribute(Attribute.MAX_HEALTH);
                result.add(new GolemInfo(slot, GolemState.ALIVE, living.getHealth(),
                        maxHealth == null ? living.getHealth() : maxHealth.getValue(), row.home()));
            } else {
                result.add(new GolemInfo(slot, row.entityId() == null ? GolemState.DEAD : GolemState.UNLOADED,
                        0, 0, row.home()));
            }
        }
        return result;
    }

    /**
     * Sitios nuevos al recolocar: el principal en el centro y los secundarios repartidos
     * en círculo, en orden de número.
     */
    static Map<Integer, GolemFactory.Point> layout(double centerX, double centerZ, List<Integer> secondarySlots,
                                                   double radius) {
        Map<Integer, GolemFactory.Point> homes = new HashMap<>();
        homes.put(GolemFactory.MAIN_SLOT, new GolemFactory.Point(centerX, centerZ));
        List<GolemFactory.Point> ring = GolemFactory.ring(centerX, centerZ, secondarySlots.size(), radius);
        for (int i = 0; i < secondarySlots.size(); i++) {
            homes.put(secondarySlots.get(i), ring.get(i));
        }
        return homes;
    }

    /**
     * Recoloca los Gólems de una ciudad: el principal en {@code center} y los secundarios
     * en círculo alrededor (sobre el suelo). Los vivos y cargados se teletransportan; los
     * de chunks sin cargar vuelven con la correa cuando se carguen; los muertos y los que
     * falten aparecen en su sitio nuevo.
     *
     * @return cuántos Gólems tiene ahora la ciudad
     */
    public int move(City city, Location center) {
        World world = center.getWorld();
        Set<Integer> slots = new TreeSet<>(slotsOf(city.id()));
        slots.addAll(missingSlots(slots, stats.apply(city.id()).secondaryCount()));
        List<Integer> secondaries = slots.stream().filter(slot -> slot != GolemFactory.MAIN_SLOT).toList();
        Map<Integer, GolemFactory.Point> homes = layout(center.getX(), center.getZ(), secondaries,
                secondaryRadius.getAsDouble());
        for (int slot : slots) {
            GolemFactory.Point point = homes.get(slot);
            CityLocation home;
            if (slot == GolemFactory.MAIN_SLOT) {
                home = new CityLocation(world.getName(), center.getX(), center.getY(), center.getZ(), 0, 0);
            } else {
                int bx = (int) Math.floor(point.x());
                int bz = (int) Math.floor(point.z());
                home = new CityLocation(world.getName(), bx + 0.5, world.getHighestBlockYAt(bx, bz) + 1, bz + 0.5, 0, 0);
            }
            Row old = golems.get(new Key(city.id(), slot));
            Row moved = new Row(city.id(), slot, old == null ? null : old.entityId(), home);
            Entity entity = moved.entityId() == null ? null : server.getEntity(moved.entityId());
            if (entity != null && entity.isValid()) {
                set(moved);
                entity.teleport(toLocation(world, home));
            } else if (moved.entityId() != null) {
                set(moved); // en un chunk sin cargar: la correa lo traerá al cargarse
            } else {
                spawnAt(moved, city.name());
            }
        }
        logger.info("Gólems de " + city.name() + " recolocados en " + world.getName() + " "
                + Math.round(center.getX()) + ", " + Math.round(center.getY()) + ", " + Math.round(center.getZ()) + ".");
        return slots.size();
    }

    /**
     * Repone ya los Gólems que falten (cargando su chunk si hace falta) y cura a los vivos.
     * Si uno "perdido" estaba en realidad en un chunk sin cargar, al cargarse se borra
     * como duplicado (checkLoaded).
     *
     * @return cuántos se crearon
     */
    public int respawnNow(City city) {
        int before = count(city.id());
        int created = 0;
        for (int slot : slotsOf(city.id())) {
            Row row = golems.get(new Key(city.id(), slot));
            Entity entity = row.entityId() == null ? null : server.getEntity(row.entityId());
            if (entity == null || !entity.isValid()) {
                spawnAt(row, city.name());
                created++;
            }
        }
        ensureGolems(city); // los números que falten del todo
        created += count(city.id()) - before;
        healAll(city.id());
        return created;
    }

    // ---------------------------------------------------------------- nivel del Gólem (paso 9.1)

    /**
     * Aplica el nivel actual del Gólem de una ciudad (ya guardado en GolemLevelManager):
     * - si sobran secundarios (un admin bajó el nivel), se quitan;
     * - los secundarios se recolocan en círculo alrededor del principal, con los nuevos
     *   (así quedan repartidos por igual), igual que /cc golems move;
     * - los vivos y cargados ajustan su vida máxima en proporción. Los de chunks sin
     *   cargar se ajustan al cargarse (syncHealth desde checkLoaded).
     */
    public void applyLevel(City city, int level) {
        int count = stats.apply(city.id()).secondaryCount();
        for (int slot : slotsOf(city.id())) {
            if (slot > count) {
                forgetSlot(new Key(city.id(), slot));
            }
        }
        Row main = golems.get(new Key(city.id(), GolemFactory.MAIN_SLOT));
        CityLocation center = main != null ? main.home() : city.spawn();
        World world = server.getWorld(center.world());
        if (world == null) {
            logger.warning("No se pueden recolocar los Gólems de " + city.name() + " (nivel " + level
                    + "): el mundo '" + center.world() + "' no está cargado.");
            return;
        }
        move(city, toLocation(world, center));
        for (int slot : slotsOf(city.id())) {
            Row row = golems.get(new Key(city.id(), slot));
            if (row.entityId() != null && server.getEntity(row.entityId()) instanceof LivingEntity living
                    && living.isValid()) {
                syncHealth(living, row.key());
            }
        }
        logger.info("Nivel " + level + " del Gólem aplicado en " + city.name() + ": " + count + " secundarios.");
    }

    /** Quita un Gólem que sobra: su fila (se borra al guardar) y su entidad si está cargada. */
    private void forgetSlot(Key key) {
        Row row = golems.remove(key);
        if (row == null) {
            return;
        }
        if (row.entityId() != null) {
            byEntity.remove(row.entityId());
            Entity entity = server.getEntity(row.entityId());
            if (entity != null) {
                entity.remove(); // si su chunk no está cargado, se borra al cargarse (ya no tiene fila)
            }
        }
        warned.remove(key);
        dirty.add(key);
    }

    /**
     * Pone la vida máxima del nivel actual a un Gólem que tenga otra, conservando la
     * proporción de vida (un Gólem al 50 % queda al 50 % de su nueva vida máxima).
     */
    private void syncHealth(LivingEntity living, Key key) {
        AttributeInstance maxHealth = living.getAttribute(Attribute.MAX_HEALTH);
        if (maxHealth == null) {
            return;
        }
        double target = stats.apply(key.cityId()).health(key.slot());
        if (maxHealth.getBaseValue() == target) {
            return;
        }
        double oldMax = maxHealth.getValue();
        maxHealth.setBaseValue(target);
        living.setHealth(scaledHealth(living.getHealth(), oldMax, maxHealth.getValue()));
    }

    /** Vida que conserva la proporción al pasar de oldMax a newMax de vida máxima (nunca más que newMax). */
    static double scaledHealth(double health, double oldMax, double newMax) {
        if (oldMax <= 0) {
            return newMax;
        }
        return Math.min(newMax, health / oldMax * newMax);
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

    /**
     * Borra un Gólem marcado que no es el que apunta su fila (ciudad eliminada, duplicado
     * o secundario que sobra). Si es el bueno, le ajusta la vida al nivel actual.
     */
    private void checkLoaded(Entity entity) {
        Optional<GolemFactory.Tag> tag = factory.tagOf(entity);
        if (tag.isEmpty()) {
            return;
        }
        Row row = golems.get(new Key(tag.get().cityId(), tag.get().slot()));
        if (row == null || !entity.getUniqueId().equals(row.entityId())) {
            entity.remove();
        } else if (entity instanceof LivingEntity living) {
            syncHealth(living, row.key());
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
