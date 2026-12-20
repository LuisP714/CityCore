package com.mineglicht.citycore.core.command;

import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.bukkit.command.CommandSender;

import com.mineglicht.citycore.core.admin.AdminPermission;
import com.mineglicht.citycore.core.message.MessageService;

import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;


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
    private final MessageService messages;

    public CcCommand(CommandRegistry registry, Logger logger, MessageService messages) {
        this.registry = registry;
        this.logger = logger;
        this.messages = messages;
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
            messages.send(sender, "command.unknown");
            return;
        }
        SubCommand command = found.get();
        if (!AdminPermission.has(sender, command.getPermission())) {
            messages.send(sender, "command.no-permission", "command", command.getName());
            return;
        }

        String[] rest = Arrays.copyOfRange(args, 1, args.length);
        try {
            command.execute(sender, rest);
        } catch (RuntimeException e) {
            // Un fallo en un subcomando no debe dejar al jugador sin respuesta.
            logger.log(Level.SEVERE, "Error al ejecutar /cc " + command.getName() + ".", e);
            messages.send(sender, "command.internal-error");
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
        messages.send(sender, "help.header");
        if (available.isEmpty()) {
            messages.send(sender, "help.empty");
            return;
        }
        for (SubCommand command : available) {
            String usage = command.getUsage().isEmpty() ? "" : " " + command.getUsage();
            // La descripción se puede cambiar en messages.yml (help.commands.<nombre>);
            // si no está, se usa la del código.
            String descriptionKey = "help.commands." + command.getName();
            Object description = messages.has(descriptionKey) ? messages.get(descriptionKey)
                    : command.getDescription();
            messages.send(sender, "help.entry", "command", command.getName(), "usage", usage,
                    "description", description);
        }
    }
}
