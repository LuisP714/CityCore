package com.mineglicht.citycore.jp.internal.listeners;

import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerJoinEvent;

import com.mineglicht.citycore.core.message.MessageService;
import com.mineglicht.citycore.core.storage.DatabaseProvider;
import com.mineglicht.citycore.jp.internal.JpRepository;
import com.mineglicht.citycore.jp.internal.JpServiceImpl;

/**
 * Carga el saldo de JP de cada jugador al conectarse, para que esté en memoria
 * antes de que entre al mundo.
 */
public class JpLoadListener implements Listener {

    /**
     * Espera máxima a la base de datos al conectarse (un valor técnico, no de juego):
     * normalmente responde en milisegundos; si no, mejor rechazar la conexión que
     * dejar entrar a alguien sin saldo.
     */
    private static final long LOAD_TIMEOUT_SECONDS = 10;

    private final JpServiceImpl jp;
    private final JpRepository repository;
    private final DatabaseProvider database;
    private final MessageService messages;
    private final Logger logger;

    public JpLoadListener(JpServiceImpl jp, JpRepository repository, DatabaseProvider database,
                          MessageService messages, Logger logger) {
        this.jp = jp;
        this.repository = repository;
        this.database = database;
        this.messages = messages;
        this.logger = logger;
    }

    /**
     * Paper lanza este evento en un hilo aparte (no el principal), así que aquí
     * sí se puede esperar a la base de datos sin congelar el servidor.
     * HIGHEST: después de los demás plugins, para no cargar a alguien que otro rechazó.
     */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPreLogin(AsyncPlayerPreLoginEvent event) {
        if (event.getLoginResult() != AsyncPlayerPreLoginEvent.Result.ALLOWED) {
            return;
        }
        UUID playerId = event.getUniqueId();
        if (jp.isLoaded(playerId)) {
            return; // ya estaba en memoria (por ejemplo, salió hace poco): manda la memoria
        }
        try {
            long balance = database.submit(c -> repository.load(c, playerId))
                    .get(LOAD_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            jp.putLoaded(playerId, balance);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            reject(event, e);
        } catch (Exception e) {
            reject(event, e);
        }
    }

    /**
     * Red de seguridad: si alguien entró sin pasar por la carga (por ejemplo, el
     * plugin se activó entre su pre-conexión y su entrada), se carga ahora.
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent event) {
        UUID playerId = event.getPlayer().getUniqueId();
        if (!jp.isLoaded(playerId)) {
            database.submit(c -> repository.load(c, playerId))
                    .thenAccept(balance -> jp.putLoaded(playerId, balance))
                    .exceptionally(error -> {
                        logger.log(Level.SEVERE, "No se pudo cargar el saldo de JP de " + playerId + ".", error);
                        return null;
                    });
        }
    }

    private void reject(AsyncPlayerPreLoginEvent event, Exception error) {
        logger.log(Level.SEVERE, "No se pudo cargar el saldo de JP de " + event.getName()
                + "; se rechaza la conexión.", error);
        event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER, messages.get("jp.load-failed"));
    }
}
