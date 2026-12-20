package com.mineglicht.citycore.core.command;

import org.bukkit.command.CommandSender;

import com.mineglicht.citycore.core.admin.AdminPermission;
import com.mineglicht.citycore.core.admin.AuditLog;
import com.mineglicht.citycore.core.config.ConfigManager;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

/**
 * /cc reload: vuelve a leer config.yml sin reiniciar el servidor.
 *
 * Si el archivo nuevo tiene un error, ConfigManager mantiene la configuración
 * anterior. Para que los cambios se noten, los módulos deben leer los valores
 * de ConfigManager cuando los usan, no copiarlos al arrancar.
 */
public class ReloadCommand implements SubCommand {

    private final ConfigManager config;
    private final AuditLog audit;

    public ReloadCommand(ConfigManager config, AuditLog audit) {
        this.config = config;
        this.audit = audit;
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
        return "Recarga config.yml";
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        try {
            config.reload();
        } catch (IllegalStateException e) {
            audit.record(sender, "config.reload", "error: " + e.getMessage());
            sender.sendMessage(Component.text(e.getMessage() + " Se mantiene la configuración anterior.",
                    NamedTextColor.RED));
            return;
        }
        audit.record(sender, "config.reload", "");
        sender.sendMessage(Component.text("config.yml recargado.", NamedTextColor.GREEN));
    }
}
