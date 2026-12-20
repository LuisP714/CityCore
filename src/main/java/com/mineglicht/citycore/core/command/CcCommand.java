package com.mineglicht.citycore.core.command;

import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.bukkit.command.CommandSender;

import com.mineglicht.citycore.core.admin.AdminPermission;

import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

/**
 * Comando raíz /cc. No hace nada por sí mismo: busca el subcomando en el
 * {@link CommandRegistry}, comprueba el permiso y lo ejecuta.
 *
 * Usa BasicCommand de Paper: se registra desde el código (no hace falta
 * declararlo en plugin.yml) y trae autocompletado con Tab.
 */
public class CcCommand implements BasicCommand {

    public static final String LABEL = "cc";

    private final CommandRegistry registry;
    private final Logger logger;

    public CcCommand(CommandRegistry registry, Logger logger) {
        this.registry = registry;
        this.logger = logger;
    }

    @Override
    public void execute(CommandSourceStack source, String[] args) {
        CommandSender sender = source.getSender();
        if (args.length == 0 || args[0].equalsIgnoreCase(CommandRegistry.HELP)) {
            sendHelp(sender);
            return;
        }

        Optional<SubCommand> found = registry.find(args[0]);
        if (found.isEmpty()) {
            sender.sendMessage(Component.text("Subcomando desconocido. Usa /cc help.", NamedTextColor.RED));
            return;
        }
        SubCommand command = found.get();
        if (!AdminPermission.has(sender, command.getPermission())) {
            sender.sendMessage(Component.text("No tienes permiso para usar /cc " + command.getName() + ".",
                    NamedTextColor.RED));
            return;
        }

        String[] rest = Arrays.copyOfRange(args, 1, args.length);
        try {
            command.execute(sender, rest);
        } catch (RuntimeException e) {
            // Un fallo en un subcomando no debe dejar al jugador sin respuesta.
            logger.log(Level.SEVERE, "Error al ejecutar /cc " + command.getName() + ".", e);
            sender.sendMessage(Component.text("Ocurrió un error interno. Avisa a un administrador.",
                    NamedTextColor.RED));
        }
    }

    @Override
    public Collection<String> suggest(CommandSourceStack source, String[] args) {
        CommandSender sender = source.getSender();
        // Al escribir "/cc " Paper puede pasar args vacío o con un "" al final.
        if (args.length <= 1) {
            String typed = args.length == 0 ? "" : args[0];
            return registry.suggestNames(typed, sender::hasPermission);
        }
        Optional<SubCommand> found = registry.find(args[0]);
        if (found.isEmpty() || !AdminPermission.has(sender, found.get().getPermission())) {
            return List.of();
        }
        return found.get().suggest(sender, Arrays.copyOfRange(args, 1, args.length));
    }

    private void sendHelp(CommandSender sender) {
        List<SubCommand> available = registry.available(sender::hasPermission);
        sender.sendMessage(Component.text("CityCore — comandos disponibles:", NamedTextColor.GOLD));
        if (available.isEmpty()) {
            sender.sendMessage(Component.text("  (ninguno)", NamedTextColor.GRAY));
            return;
        }
        for (SubCommand command : available) {
            String usage = command.getUsage().isEmpty() ? "" : " " + command.getUsage();
            sender.sendMessage(Component.text("  /cc " + command.getName() + usage, NamedTextColor.YELLOW)
                    .append(Component.text(" — " + command.getDescription(), NamedTextColor.GRAY)));
        }
    }
}
