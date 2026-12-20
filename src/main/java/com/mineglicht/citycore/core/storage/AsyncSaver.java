package com.mineglicht.citycore.core.storage;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.logging.Level;
import java.util.logging.Logger;

import com.mineglicht.citycore.core.storage.DatabaseProvider.SqlAction;

/**
 * Guardado periódico de los datos que viven en memoria.
 *
 * Cada ciclo (lo lanza CityCore cada storage.save-interval segundos):
 * 1. En el hilo principal, pide a cada módulo una COPIA de lo que cambió.
 *    Copiar es rápido y evita que la base de datos lea datos a medio modificar.
 * 2. Escribe todas las copias en el hilo de la base de datos, en UNA sola
 *    transacción (un único acceso a disco por ciclo).
 *
 * Para no gastar recursos: si ningún módulo tiene cambios no se toca la base de
 * datos, y si el guardado anterior aún no terminó, el ciclo se salta (los
 * cambios siguen pendientes y entran en el siguiente).
 */
public class AsyncSaver {

    /** Un módulo que guarda datos. */
    public interface SaveParticipant {

        /**
         * Se llama en el hilo principal. Copia los datos que cambiaron desde el
         * último guardado, los marca como guardados y devuelve la escritura
         * (que se ejecutará en el hilo de la base de datos). Devuelve null si
         * no hay cambios.
         */
        SqlAction snapshot();

        /**
         * Se llama en el hilo principal si la escritura de la última copia falló:
         * el módulo debe volver a marcar esos datos como pendientes.
         */
        default void onSaveFailed() {
        }
    }

    private final DatabaseProvider database;
    private final Logger logger;
    private final Executor mainThread;
    private final Map<String, SaveParticipant> participants = new LinkedHashMap<>();

    private CompletableFuture<Void> running = CompletableFuture.completedFuture(null);

    /**
     * @param mainThread ejecuta una tarea en el hilo principal del servidor
     *                   (en el plugin, con el scheduler de Bukkit)
     */
    public AsyncSaver(DatabaseProvider database, Logger logger, Executor mainThread) {
        this.database = database;
        this.logger = logger;
        this.mainThread = mainThread;
    }

    /** Lo llaman los módulos en su onEnable. */
    public void register(String name, SaveParticipant participant) {
        if (participants.putIfAbsent(name, participant) != null) {
            throw new IllegalStateException("Ya hay un participante de guardado llamado '" + name + "'.");
        }
    }

    /** Lanza un ciclo de guardado. Llamar desde el hilo principal. */
    public CompletableFuture<Void> saveNow() {
        if (!running.isDone()) {
            return running; // el anterior sigue escribiendo: estos cambios entrarán en el próximo ciclo
        }

        List<SaveParticipant> included = new ArrayList<>();
        List<SqlAction> writes = new ArrayList<>();
        for (Map.Entry<String, SaveParticipant> entry : participants.entrySet()) {
            try {
                SqlAction write = entry.getValue().snapshot();
                if (write != null) {
                    included.add(entry.getValue());
                    writes.add(write);
                }
            } catch (RuntimeException e) {
                logger.log(Level.SEVERE, "Error al preparar el guardado de '" + entry.getKey() + "'.", e);
            }
        }
        if (writes.isEmpty()) {
            return CompletableFuture.completedFuture(null); // nada que guardar: no se toca la base de datos
        }

        running = database.execute(connection -> DatabaseProvider.inTransaction(connection, c -> {
            for (SqlAction write : writes) {
                write.run(c);
            }
        })).exceptionally(error -> {
            logger.log(Level.SEVERE, "Falló el guardado de datos; se reintentará en el próximo ciclo.", error);
            notifyFailure(included);
            return null;
        });
        return running;
    }

    /**
     * Último guardado al apagar el plugin: espera al guardado en curso, guarda
     * lo que quede y espera a que termine. Llamar desde el hilo principal.
     */
    public void shutdown() {
        running.join();
        saveNow().join();
    }

    private void notifyFailure(List<SaveParticipant> failed) {
        try {
            mainThread.execute(() -> failed.forEach(SaveParticipant::onSaveFailed));
        } catch (RuntimeException e) {
            // Por ejemplo, si el plugin ya se está apagando y no acepta tareas nuevas.
            logger.log(Level.SEVERE, "No se pudo avisar a los módulos del fallo de guardado.", e);
        }
    }
}
