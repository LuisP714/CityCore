package com.mineglicht.citycore.core.command;

import org.bukkit.command.CommandSender;

import com.mineglicht.citycore.core.admin.AdminPermission;
import com.mineglicht.citycore.core.admin.AuditLog;
import com.mineglicht.citycore.core.config.ConfigManager;
import com.mineglicht.citycore.core.message.MessageService;

/**
 * /cc reload: vuelve a leer config.yml y messages.yml sin reiniciar el servidor.
 *
 * Si el archivo nuevo tiene un error, ConfigManager mantiene la configuración
 * anterior. Para que los cambios se noten, los módulos deben leer los valores
 * de ConfigManager cuando los usan, no copiarlos al arrancar.
 */
public class ReloadCommand implements SubCommand {

    private final ConfigManager config;
    private final AuditLog audit;
    private final MessageService messages;

    public ReloadCommand(ConfigManager config, AuditLog audit, MessageService messages) {
        this.config = config;
        this.audit = audit;
        this.messages = messages;
    }

    @Override
    public String getName() {
        return "reload";
    }

    @Override
    public String getPermission() {
        return AdminPermission.RELOAD;
    }

    @Override
    public String getDescription() {
        return "Recarga config.yml y messages.yml";
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        // Cada archivo por separado: un error en uno no impide recargar el otro.
        // Primero los mensajes, para que el resultado ya salga con los textos nuevos.
        String messagesError = reload(messages::reload);
        String configError = reload(config::reload);
        audit.record(sender, "config.reload", (configError == null ? "" : "config: " + configError + " ")
                + (messagesError == null ? "" : "messages: " + messagesError));
        report(sender, "config.yml", configError);
        report(sender, "messages.yml", messagesError);
    }

    /** Recarga y devuelve el error, o null si fue bien. */
    private static String reload(Runnable action) {
        try {
            action.run();
            return null;
        } catch (IllegalStateException e) {
            return e.getMessage();
        }
    }

    private void report(CommandSender sender, String file, String error) {
        if (error == null) {
            messages.send(sender, "reload.success", "file", file);
        } else {
            messages.send(sender, "reload.error", "file", file, "error", error);
        }
    }
}
