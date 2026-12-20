package com.mineglicht.citycore.core.timer;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.function.LongSupplier;
import java.util.logging.Level;
import java.util.logging.Logger;

import com.mineglicht.citycore.core.storage.AsyncSaver;
import com.mineglicht.citycore.core.storage.DatabaseProvider;
import com.mineglicht.citycore.core.storage.DatabaseProvider.SqlAction;
import com.mineglicht.citycore.core.storage.MigrationRunner;

/**
 * Temporizadores de todos los módulos (recuperación de una ciudad, asedios...).
 *
 * Cómo funciona:
 * - Un "reloj del plugin" cuenta milisegundos y SOLO avanza mientras el servidor
 *   está encendido. Cada temporizador guarda en qué momento de ese reloj vence.
 *   Así, tras un reinicio, cada temporizador conserva su tiempo restante (lo que
 *   pide la especificación): el tiempo apagado no cuenta.
 * - El reloj mide tiempo real (no ticks): con lag, 10 minutos siguen siendo 10.
 * - CityCore llama a {@link #tick()} una vez por segundo. Los temporizadores
 *   están en una cola ordenada por vencimiento, así que cada tick solo mira el
 *   primero: el coste casi no depende de cuántos haya.
 * - Persistentes: se guardan en la base de datos (filas solo al crear, cancelar
 *   o vencer; el reloj, una fila por ciclo y solo si hay alguno activo).
 *   No persistentes: solo en memoria; se pierden al reiniciar (p. ej. asedios,
 *   que la especificación cancela si el servidor se reinicia).
 *
 * Todo se usa desde el hilo principal, excepto la base de datos, que va por
 * {@link DatabaseProvider} y {@link AsyncSaver}.
 */
public class PersistentTimerService implements AsyncSaver.SaveParticipant {

    /** Qué hacer cuando vence un temporizador de cierto tipo. Se ejecuta en el hilo principal. */
    @FunctionalInterface
    public interface ExpiryHandler {
        void onExpire(String timerId);
    }

    /** Id del módulo para MigrationRunner (las tablas de core). */
    static final String MODULE_ID = "core";
    static final String CLOCK_KEY = "timer_clock";

    /** Migraciones de las tablas de temporizadores. Nunca modificar una ya publicada. */
    static final List<SqlAction> MIGRATIONS = List.of(
            MigrationRunner.sql(
                    "CREATE TABLE core_timers (id TEXT PRIMARY KEY, type TEXT NOT NULL, expires_at INTEGER NOT NULL)",
                    "CREATE TABLE core_state (name TEXT PRIMARY KEY, value INTEGER NOT NULL)"));

    private record Timer(String id, String type, long expiresAt, boolean persistent) {
    }

    private record Loaded(long clock, List<Timer> timers) {
    }

    private final DatabaseProvider database;
    private final MigrationRunner migrations;
    private final Logger logger;
    private final LongSupplier nanoTime;

    private final Map<String, ExpiryHandler> handlers = new HashMap<>();
    private final Map<String, Timer> timers = new HashMap<>();
    private final PriorityQueue<Timer> queue =
            new PriorityQueue<>(Comparator.comparingLong(Timer::expiresAt).thenComparing(Timer::id));

    /** Ids de temporizadores persistentes cuyo estado en la base de datos está desactualizado. */
    private final Set<String> dirty = new LinkedHashSet<>();
    private List<String> lastSnapshot = List.of();
    private int persistentCount;

    /** Valor del reloj del plugin en el instante clockStartNanos. */
    private long clockBase;
    private long clockStartNanos;

    /**
     * @param nanoTime fuente de tiempo (en el plugin, System::nanoTime; en las pruebas, un reloj falso)
     */
    public PersistentTimerService(DatabaseProvider database, MigrationRunner migrations,
                                  Logger logger, LongSupplier nanoTime) {
        this.database = database;
        this.migrations = migrations;
        this.logger = logger;
        this.nanoTime = nanoTime;
        this.clockStartNanos = nanoTime.getAsLong();
    }

    /**
     * Crea las tablas si hace falta y carga el reloj y los temporizadores guardados.
     * Se llama una vez al arrancar, antes de activar los módulos (espera a la base de datos).
     */
    public void load() {
        migrations.migrate(MODULE_ID, MIGRATIONS).join();
        Loaded loaded = database.submit(PersistentTimerService::read).join();

        clockBase = loaded.clock();
        clockStartNanos = nanoTime.getAsLong();
        for (Timer timer : loaded.timers()) {
            add(timer);
        }
        logger.info("Temporizadores cargados: " + loaded.timers().size() + ".");
    }

    /** Lo llaman los módulos en su onEnable, una vez por cada tipo de temporizador que usen. */
    public void registerHandler(String type, ExpiryHandler handler) {
        if (type == null || type.isBlank() || handler == null) {
            throw new IllegalArgumentException("El tipo y la acción del temporizador no pueden estar vacíos.");
        }
        if (handlers.putIfAbsent(type, handler) != null) {
            throw new IllegalStateException("Ya hay una acción registrada para los temporizadores de tipo '" + type + "'.");
        }
    }

    /**
     * Inicia un temporizador.
     *
     * @param id         único, por ejemplo "recovery:" + idCiudad
     * @param type       tipo con una acción registrada en {@link #registerHandler}
     * @param duration   mayor que cero
     * @param persistent true si debe sobrevivir a un reinicio del servidor
     */
    public void start(String id, String type, Duration duration, boolean persistent) {
        if (id == null || id.isBlank() || type == null || type.isBlank()) {
            throw new IllegalArgumentException("El id y el tipo del temporizador no pueden estar vacíos.");
        }
        if (duration == null || duration.isNegative() || duration.isZero()) {
            throw new IllegalArgumentException("La duración del temporizador '" + id + "' debe ser mayor que cero.");
        }
        if (timers.containsKey(id)) {
            throw new IllegalStateException("Ya hay un temporizador activo con el id '" + id + "'.");
        }
        Timer timer = new Timer(id, type, now() + duration.toMillis(), persistent);
        add(timer);
        if (persistent) {
            dirty.add(id);
        }
    }

    /** Cancela el temporizador sin ejecutar su acción. Devuelve false si no existía. */
    public boolean cancel(String id) {
        Timer timer = timers.get(id);
        if (timer == null) {
            return false;
        }
        remove(timer);
        return true;
    }

    public boolean isRunning(String id) {
        return timers.containsKey(id);
    }

    /** Tiempo que le falta al temporizador, o vacío si no está activo. */
    public Optional<Duration> remaining(String id) {
        Timer timer = timers.get(id);
        if (timer == null) {
            return Optional.empty();
        }
        return Optional.of(Duration.ofMillis(Math.max(0, timer.expiresAt() - now())));
    }

    /** Ejecuta los temporizadores vencidos. CityCore lo llama cada segundo en el hilo principal. */
    public void tick() {
        long now = now();
        while (!queue.isEmpty() && queue.peek().expiresAt() <= now) {
            Timer timer = queue.peek();
            // Se quita antes de avisar: así la acción puede volver a iniciar un temporizador con el mismo id.
            remove(timer);
            ExpiryHandler handler = handlers.get(timer.type());
            if (handler == null) {
                logger.warning("El temporizador '" + timer.id() + "' venció, pero nadie maneja el tipo '"
                        + timer.type() + "'. Se descarta.");
                continue;
            }
            try {
                handler.onExpire(timer.id());
            } catch (RuntimeException e) {
                logger.log(Level.SEVERE, "Error en la acción del temporizador '" + timer.id() + "'.", e);
            }
        }
    }

    /** Milisegundos del reloj del plugin (solo avanza con el servidor encendido). */
    long now() {
        return clockBase + (nanoTime.getAsLong() - clockStartNanos) / 1_000_000L;
    }

    // ---------- Guardado (AsyncSaver) ----------

    @Override
    public SqlAction snapshot() {
        if (persistentCount == 0 && dirty.isEmpty()) {
            return null; // nada persistente: no se toca la base de datos
        }
        // Copia en el hilo principal de lo que hay que escribir.
        long clock = now();
        List<Timer> upserts = new ArrayList<>();
        List<String> deletes = new ArrayList<>();
        for (String id : dirty) {
            Timer timer = timers.get(id);
            if (timer != null && timer.persistent()) {
                upserts.add(timer);
            } else {
                deletes.add(id);
            }
        }
        lastSnapshot = new ArrayList<>(dirty);
        dirty.clear();

        return connection -> {
            try (PreparedStatement s = connection.prepareStatement(
                    "INSERT INTO core_state (name, value) VALUES (?, ?) "
                            + "ON CONFLICT(name) DO UPDATE SET value = excluded.value")) {
                s.setString(1, CLOCK_KEY);
                s.setLong(2, clock);
                s.executeUpdate();
            }
            if (!upserts.isEmpty()) {
                try (PreparedStatement s = connection.prepareStatement(
                        "INSERT OR REPLACE INTO core_timers (id, type, expires_at) VALUES (?, ?, ?)")) {
                    for (Timer timer : upserts) {
                        s.setString(1, timer.id());
                        s.setString(2, timer.type());
                        s.setLong(3, timer.expiresAt());
                        s.addBatch();
                    }
                    s.executeBatch();
                }
            }
            if (!deletes.isEmpty()) {
                try (PreparedStatement s = connection.prepareStatement("DELETE FROM core_timers WHERE id = ?")) {
                    for (String id : deletes) {
                        s.setString(1, id);
                        s.addBatch();
                    }
                    s.executeBatch();
                }
            }
        };
    }

    @Override
    public void onSaveFailed() {
        dirty.addAll(lastSnapshot); // el reloj se vuelve a escribir en el próximo ciclo de todas formas
    }

    // ---------- Interno ----------

    private void add(Timer timer) {
        timers.put(timer.id(), timer);
        queue.add(timer);
        if (timer.persistent()) {
            persistentCount++;
        }
    }

    private void remove(Timer timer) {
        timers.remove(timer.id());
        queue.remove(timer); // recorre la cola, pero hay pocos temporizadores activos
        if (timer.persistent()) {
            persistentCount--;
            dirty.add(timer.id());
        }
    }

    private static Loaded read(Connection connection) throws SQLException {
        long clock = 0;
        try (PreparedStatement s = connection.prepareStatement("SELECT value FROM core_state WHERE name = ?")) {
            s.setString(1, CLOCK_KEY);
            try (ResultSet result = s.executeQuery()) {
                if (result.next()) {
                    clock = result.getLong(1);
                }
            }
        }
        List<Timer> loaded = new ArrayList<>();
        try (PreparedStatement s = connection.prepareStatement("SELECT id, type, expires_at FROM core_timers");
             ResultSet result = s.executeQuery()) {
            while (result.next()) {
                loaded.add(new Timer(result.getString(1), result.getString(2), result.getLong(3), true));
            }
        }
        return new Loaded(clock, loaded);
    }
}
