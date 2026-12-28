package com.mineglicht.citycore.economy.internal.commands;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.bukkit.Server;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.command.RemoteConsoleCommandSender;
import org.bukkit.entity.Player;

import com.mineglicht.citycore.core.admin.AdminPermission;
import com.mineglicht.citycore.core.admin.AuditLog;
import com.mineglicht.citycore.core.command.SubCommand;
import com.mineglicht.citycore.core.message.MessageService;
import com.mineglicht.citycore.economy.internal.PremiumLedger;

/**
 * /cc gm: GLICHTMINES (la moneda de la tienda web).
 *   /cc gm                                               tu saldo (citycore.gm)
 *   /cc gm &lt;jugador&gt;                                     el saldo de otro (citycore.admin.gm)
 *   /cc gm give &lt;jugador|uuid&gt; &lt;cantidad&gt; [referencia]   solo consola: entrega de la tienda web
 *   /cc gm take &lt;jugador|uuid&gt; &lt;cantidad&gt; [referencia]   solo consola: devolución o contracargo
 *
 * give y take solo desde la consola (o RCON): así ningún admin dentro del juego,
 * ni un bloque de comandos, puede crear GLICHTMINES. Con el UUID se entregan
 * también a jugadores que aún no han entrado al servidor.
 */
public class PremiumCommand implements SubCommand {

    static final String ADMIN_PERMISSION = AdminPermission.admin("gm");
    private static final List<String> OPERATIONS = List.of("give", "take");

    private final PremiumLedger ledger;
    private final Server server;
    private final AuditLog audit;
    private final MessageService messages;

    public PremiumCommand(PremiumLedger ledger, Server server, AuditLog audit, MessageService messages) {
        this.ledger = ledger;
        this.server = server;
        this.audit = audit;
        this.messages = messages;
    }

    @Override
    public String getName() {
        return "gm";
    }

    @Override
    public String getPermission() {
        return AdminPermission.player("gm");
    }

    @Override
    public String getUsage() {
        return "[jugador | give|take <jugador|uuid> <cantidad> [referencia]]";
    }

    @Override
    public String getDescription() {
        return "Muestra tu saldo de GLICHTMINES";
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        if (args.length == 0) {
            if (sender instanceof Player player) {
                messages.send(sender, "gm.balance", "amount", ledger.balance(player.getUniqueId()));
            } else {
                messages.send(sender, "command.usage", "command", getName(), "usage", getUsage());
            }
            return;
        }
        String operation = args[0].toLowerCase(Locale.ROOT);
        if (OPERATIONS.contains(operation)) {
            move(sender, operation.equals("give"), args);
        } else {
            showOther(sender, args[0]);
        }
    }

    private void showOther(CommandSender sender, String typed) {
        if (!sender.hasPermission(ADMIN_PERMISSION)) {
            messages.send(sender, "command.no-permission", "command", getName() + " " + typed);
            return;
        }
        Optional<Target> target = findTarget(typed);
        if (target.isEmpty()) {
            messages.send(sender, "gm.unknown-player", "player", typed);
            return;
        }
        messages.send(sender, "gm.balance-other", "player", target.get().name(),
                "amount", ledger.balance(target.get().id()));
    }

    private void move(CommandSender sender, boolean give, String[] args) {
        if (!(sender instanceof ConsoleCommandSender) && !(sender instanceof RemoteConsoleCommandSender)) {
            messages.send(sender, "gm.console-only");
            return;
        }
        if (args.length < 3) {
            messages.send(sender, "command.usage", "command", getName(), "usage", getUsage());
            return;
        }
        Optional<Target> target = findTarget(args[1]);
        if (target.isEmpty()) {
            messages.send(sender, "gm.unknown-player", "player", args[1]);
            return;
        }
        Optional<Long> amount = EconomyCommands.parseAmount(args[2]);
        if (amount.isEmpty()) {
            messages.send(sender, "money.invalid-amount");
            return;
        }
        String reference = args.length > 3 ? String.join(" ", Arrays.copyOfRange(args, 3, args.length)) : "-";
        UUID id = target.get().id();
        String name = target.get().name();
        long value = amount.get();
        if (give) {
            ledger.give(id, value);
            messages.send(sender, "gm.given", "player", name, "amount", value, "balance", ledger.balance(id));
            Player online = server.getPlayer(id);
            if (online != null) {
                messages.send(online, "gm.received", "amount", value, "balance", ledger.balance(id));
            }
        } else {
            value = ledger.take(id, value);
            messages.send(sender, "gm.taken", "player", name, "amount", value, "balance", ledger.balance(id));
        }
        audit.record(sender, "gm." + (give ? "give" : "take"), "jugador=" + name + " uuid=" + id
                + " cantidad=" + value + " saldo=" + ledger.balance(id) + " referencia=" + reference);
    }

    /** A quién va dirigido: su UUID y un nombre para mostrar. */
    private record Target(UUID id, String name) {
    }

    /**
     * Un UUID (cualquiera, aunque no haya entrado nunca: así lo envía la tienda web)
     * o el nombre de un jugador que el servidor ya conoce.
     */
    private Optional<Target> findTarget(String typed) {
        try {
            UUID id = UUID.fromString(typed);
            // getOfflinePlayer(UUID) no consulta a Mojang; el nombre puede no conocerse.
            String name = server.getOfflinePlayer(id).getName();
            return Optional.of(new Target(id, name == null ? typed : name));
        } catch (IllegalArgumentException notUuid) {
            return EconomyCommands.findPlayer(server, typed)
                    .map(player -> new Target(player.getUniqueId(), EconomyCommands.nameOf(player, typed)));
        }
    }

    @Override
    public List<String> suggest(CommandSender sender, String[] args) {
        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        boolean console = !(sender instanceof Player);
        List<String> options;
        if (args.length == 1 && console) {
            options = OPERATIONS;
        } else if ((args.length == 1 && sender.hasPermission(ADMIN_PERMISSION))
                || (args.length == 2 && console && OPERATIONS.contains(args[0].toLowerCase(Locale.ROOT)))) {
            options = server.getOnlinePlayers().stream().map(Player::getName).toList();
        } else {
            return List.of();
        }
        return options.stream().filter(o -> o.toLowerCase(Locale.ROOT).startsWith(typed)).toList();
    }
}
