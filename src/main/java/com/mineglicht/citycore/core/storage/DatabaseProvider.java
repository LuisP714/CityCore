package com.mineglicht.citycore.core.storage;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

/**
 * Conexión a SQLite con un único hilo propio ("CityCore-DB").
 *
 * Todo el trabajo con la base de datos pasa por aquí y se ejecuta en ese hilo,
 * nunca en el hilo principal del servidor. Como solo hay un hilo, las
 * operaciones se hacen de una en una, en el orden en que llegaron.
 */
public class DatabaseProvider {

    /** Trabajo con la base de datos que devuelve un resultado (por ejemplo, una lectura). */
    @FunctionalInterface
    public interface SqlTask<T> {
        T run(Connection connection) throws SQLException;
    }

    /** Trabajo con la base de datos sin resultado (por ejemplo, una escritura). */
    @FunctionalInterface
    public interface SqlAction {
        void run(Connection connection) throws SQLException;
    }

    public static final String THREAD_NAME = "CityCore-DB";

    // Tiempo máximo que se espera al apagar a que terminen las escrituras pendientes.
    // Es un límite técnico de seguridad, no un valor de juego.
    private static final long CLOSE_TIMEOUT_SECONDS = 30;

    private final Path file;
    private final Logger logger;
    private final ExecutorService executor;

    // Solo se usa desde el hilo de la base de datos.
    private Connection connection;

    public DatabaseProvider(Path file, Logger logger) {
        this.file = file;
        this.logger = logger;
        this.executor = Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, THREAD_NAME);
            // Daemon: si el servidor se cierra de golpe sin llamar a close(), este hilo no lo bloquea.
            thread.setDaemon(true);
            return thread;
        });
    }

    /**
     * Abre la base de datos. Se llama al arrancar el plugin y el hilo principal
     * espera a que termine: sin base de datos no se pueden cargar los módulos.
     */
    public void open() {
        executeAndWait(() -> {
            try {
                Files.createDirectories(file.toAbsolutePath().getParent());
                connection = DriverManager.getConnection("jdbc:sqlite:" + file.toAbsolutePath());
            } catch (IOException | SQLException e) {
                throw new IllegalStateException("No se pudo abrir la base de datos " + file.getFileName()
                        + ": " + e.getMessage(), e);
            }
            try (Statement statement = connection.createStatement()) {
                // WAL: las escrituras son mucho más rápidas y no bloquean las lecturas.
                statement.execute("PRAGMA journal_mode=WAL");
                // NORMAL: seguro con WAL y evita esperar al disco en cada operación.
                statement.execute("PRAGMA synchronous=NORMAL");
                statement.execute("PRAGMA foreign_keys=ON");
            } catch (SQLException e) {
                throw new IllegalStateException("No se pudo configurar la base de datos: " + e.getMessage(), e);
            }
        });
        logger.info("Base de datos abierta (" + file.getFileName() + ").");
    }

    /** Ejecuta un trabajo en el hilo de la base de datos y devuelve su resultado más tarde. */
    public <T> CompletableFuture<T> submit(SqlTask<T> task) {
        try {
            return CompletableFuture.supplyAsync(() -> {
                if (connection == null) {
                    throw new IllegalStateException("La base de datos no está abierta.");
                }
                try {
                    return task.run(connection);
                } catch (SQLException e) {
                    throw new CompletionException(e);
                }
            }, executor);
        } catch (RejectedExecutionException e) {
            return CompletableFuture.failedFuture(new IllegalStateException("La base de datos ya está cerrada."));
        }
    }

    /** Igual que submit, para trabajos sin resultado. */
    public CompletableFuture<Void> execute(SqlAction action) {
        return submit(connection -> {
            action.run(connection);
            return null;
        });
    }

    /**
     * Ejecuta varias operaciones como una sola transacción: o se guardan todas
     * o ninguna. Además es más rápido que guardar cada una por separado.
     * Llamar solo desde el hilo de la base de datos (dentro de submit/execute).
     */
    public static void inTransaction(Connection connection, SqlAction action) throws SQLException {
        connection.setAutoCommit(false);
        try {
            action.run(connection);
            connection.commit();
        } catch (SQLException | RuntimeException e) {
            connection.rollback();
            throw e;
        } finally {
            connection.setAutoCommit(true);
        }
    }

    /**
     * Termina las tareas pendientes y cierra la conexión. Se llama al apagar
     * el plugin, después del último guardado.
     */
    public void close() {
        try {
            executor.execute(() -> {
                try {
                    if (connection != null) {
                        connection.close();
                    }
                } catch (SQLException e) {
                    logger.warning("Error al cerrar la base de datos: " + e.getMessage());
                }
                connection = null;
            });
        } catch (RejectedExecutionException e) {
            return; // ya estaba cerrada
        }
        executor.shutdown();
        try {
            if (!executor.awaitTermination(CLOSE_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                logger.severe("La base de datos no terminó a tiempo; puede que se pierdan los últimos cambios.");
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    private void executeAndWait(Runnable runnable) {
        try {
            CompletableFuture.runAsync(runnable, executor).join();
        } catch (CompletionException e) {
            if (e.getCause() instanceof RuntimeException cause) {
                throw cause;
            }
            throw e;
        }
    }
}
