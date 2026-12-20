package com.mineglicht.citycore.core.admin;

import java.sql.PreparedStatement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.LongSupplier;
import java.util.logging.Logger;

import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;

import com.mineglicht.citycore.core.storage.AsyncSaver;
import com.mineglicht.citycore.core.storage.DatabaseProvider.SqlAction;
import com.mineglicht.citycore.core.storage.MigrationRunner;

/**
 * Registro de auditoría de las operaciones de administración: quién hizo qué y cuándo.
 *
 * Cada entrada se muestra en la consola al momento y se guarda en la tabla
 * core_audit. Para no tocar el disco en cada operación, las entradas se
 * acumulan en memoria y se escriben todas juntas en el siguiente ciclo del
 * {@link AsyncSaver}. Sin entradas nuevas, no se accede a la base de datos.
 *
 * En Alpha no se borran entradas antiguas (retención pendiente de definir).
 * Se usa desde el hilo principal.
 */
public class AuditLog implements AsyncSaver.SaveParticipant {

    static final String MODULE_ID = "core.audit";

    /** Migraciones de la tabla de auditoría. Nunca modificar una ya publicada. */
    static final List<SqlAction> MIGRATIONS = List.of(
            MigrationRunner.sql("CREATE TABLE core_audit ("
                    + "id INTEGER PRIMARY KEY AUTOINCREMENT, "
                    + "time INTEGER NOT NULL, "          // milisegundos desde 1970 (hora real)
                    + "actor_name TEXT NOT NULL, "
                    + "actor_uuid TEXT, "                // null si fue la consola
                    + "action TEXT NOT NULL, "
                    + "details TEXT NOT NULL)"));

    private record Entry(long time, String actorName, UUID actorId, String action, String details) {
    }

    private final MigrationRunner migrations;
    private final Logger logger;
    private final LongSupplier currentTimeMillis;

    private List<Entry> pending = new ArrayList<>();
    private List<Entry> lastSnapshot = List.of();

    /**
     * @param currentTimeMillis hora real (en el plugin, System::currentTimeMillis)
     */
    public AuditLog(MigrationRunner migrations, Logger logger, LongSupplier currentTimeMillis) {
        this.migrations = migrations;
        this.logger = logger;
        this.currentTimeMillis = currentTimeMillis;
    }

    /** Crea la tabla si hace falta. Se llama una vez al arrancar. */
    public void load() {
        migrations.migrate(MODULE_ID, MIGRATIONS).join();
    }

    /**
     * Registra una operación de administración.
     *
     * @param action  identificador corto, por ejemplo "config.reload" o "city.delete"
     * @param details datos de la operación, por ejemplo "ciudad=norte"; puede ir vacío
     */
    public void record(CommandSender actor, String action, String details) {
        UUID id = actor instanceof Entity entity ? entity.getUniqueId() : null;
        String name = id == null ? "CONSOLA" : actor.getName();
        record(name, id, action, details);
    }

    /** Versión sin Bukkit, para operaciones que no vienen de un comando (y para las pruebas). */
    public void record(String actorName, UUID actorId, String action, String details) {
        String safeDetails = details == null ? "" : details;
        pending.add(new Entry(currentTimeMillis.getAsLong(), actorName, actorId, action, safeDetails));
        logger.info("[Auditoría] " + actorName + " → " + action
                + (safeDetails.isEmpty() ? "" : " (" + safeDetails + ")"));
    }

    // ---------- Guardado (AsyncSaver) ----------

    @Override
    public SqlAction snapshot() {
        if (pending.isEmpty()) {
            return null;
        }
        List<Entry> batch = pending;
        lastSnapshot = batch;
        pending = new ArrayList<>(); // las nuevas entradas van a otra lista mientras se escribe esta
        return connection -> {
            try (PreparedStatement s = connection.prepareStatement(
                    "INSERT INTO core_audit (time, actor_name, actor_uuid, action, details) VALUES (?, ?, ?, ?, ?)")) {
                for (Entry entry : batch) {
                    s.setLong(1, entry.time());
                    s.setString(2, entry.actorName());
                    if (entry.actorId() == null) {
                        s.setNull(3, Types.VARCHAR);
                    } else {
                        s.setString(3, entry.actorId().toString());
                    }
                    s.setString(4, entry.action());
                    s.setString(5, entry.details());
                    s.addBatch();
                }
                s.executeBatch();
            }
        };
    }

    @Override
    public void onSaveFailed() {
        // Las entradas que fallaron van delante de las nuevas, para mantener el orden.
        List<Entry> retry = new ArrayList<>(lastSnapshot);
        retry.addAll(pending);
        pending = retry;
        lastSnapshot = List.of();
    }
}
