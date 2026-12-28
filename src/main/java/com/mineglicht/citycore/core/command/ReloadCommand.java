package com.mineglicht.citycore.core.command;

import java.util.ArrayList;
import java.util.List;

import org.bukkit.command.CommandSender;

import com.mineglicht.citycore.core.admin.AdminPermission;
import com.mineglicht.citycore.core.admin.AuditLog;
import com.mineglicht.citycore.core.config.ReloadRegistry;
import com.mineglicht.citycore.core.message.MessageService;

/**
 * /cc reload: vuelve a leer los archivos apuntados en el ReloadRegistry
 * (messages.yml, config.yml y los de los módulos, como economy.yml) sin
 * reiniciar el servidor.
 *
 * Si un archivo nuevo tiene un error, se mantiene el anterior. Para que los
 * cambios se noten, los módulos deben leer los valores cuando los usan (o
 * volver a leerlos al recargar), no copiarlos una sola vez al arrancar.
 */
public class ReloadCommand implements SubCommand {

    private final ReloadRegistry files;
    private final AuditLog audit;
    private final MessageService messages;

    public ReloadCommand(ReloadRegistry files, AuditLog audit, MessageService messages) {
        this.files = files;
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
        return "Recarga los archivos de configuración y los mensajes";
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        // Cada archivo por separado: un error en uno no impide recargar los demás.
        // messages.yml va primero, para que el resultado ya salga con los textos nuevos.
        List<String> failures = new ArrayList<>();
        for (ReloadRegistry.Entry entry : files.entries()) {
            String error = reload(entry.reloader());
            if (error == null) {
                messages.send(sender, "reload.success", "file", entry.fileName());
            } else {
                messages.send(sender, "reload.error", "file", entry.fileName(), "error", error);
                failures.add(entry.fileName() + ": " + error);
            }
        }
        audit.record(sender, "config.reload", String.join(" ", failures));
    }

    /** Recarga y devuelve el error, o null si fue bien. */
    private static String reload(ReloadRegistry.Reloader reloader) {
        try {
            reloader.reload();
            return null;
        } catch (IllegalStateException e) {
            return e.getMessage();
        }
    }
}
