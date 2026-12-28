package com.mineglicht.citycore.economy.internal.commands;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.bukkit.OfflinePlayer;
import org.bukkit.Server;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import com.mineglicht.citycore.core.admin.AdminPermission;
import com.mineglicht.citycore.core.command.SubCommand;
import com.mineglicht.citycore.core.message.MessageService;
import com.mineglicht.citycore.economy.internal.CoinLedger;

/**
 * /cc money: tu saldo de GLICHTCOINS.
 * Con citycore.admin.treasury: /cc money &lt;jugador&gt; (también desconectado:
 * los saldos están en memoria).
 */
public class MoneyCommand implements SubCommand {

    private final CoinLedger ledger;
    private final Server server;
    private final MessageService messages;

    public MoneyCommand(CoinLedger ledger, Server server, MessageService messages) {
        this.ledger = ledger;
        this.server = server;
        this.messages = messages;
    }

    @Override
    public String getName() {
        return "money";
    }

    @Override
    public String getPermission() {
        return AdminPermission.player("money");
    }

    @Override
    public String getUsage() {
        return "[jugador]";
    }

    @Override
    public String getDescription() {
        return "Muestra tu saldo de GLICHTCOINS";
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        if (args.length == 0) {
            if (sender instanceof Player player) {
                messages.send(sender, "money.balance", "amount", ledger.balance(player.getUniqueId()));
            } else {
                messages.send(sender, "command.usage", "command", getName(), "usage", getUsage());
            }
            return;
        }
        if (!sender.hasPermission(EconomyCommands.ADMIN_PERMISSION)) {
            messages.send(sender, "command.no-permission", "command", getName() + " " + args[0]);
            return;
        }
        Optional<OfflinePlayer> found = EconomyCommands.findPlayer(server, args[0]);
        if (found.isEmpty()) {
            messages.send(sender, "money.unknown-player", "player", args[0]);
            return;
        }
        String name = EconomyCommands.nameOf(found.get(), args[0]);
        if (!ledger.hasAccount(found.get().getUniqueId())) {
            messages.send(sender, "money.no-account", "player", name);
            return;
        }
        messages.send(sender, "money.balance-other", "player", name,
                "amount", ledger.balance(found.get().getUniqueId()));
    }

    @Override
    public List<String> suggest(CommandSender sender, String[] args) {
        if (args.length != 1 || !sender.hasPermission(EconomyCommands.ADMIN_PERMISSION)) {
            return List.of();
        }
        String typed = args[0].toLowerCase(Locale.ROOT);
        return server.getOnlinePlayers().stream().map(Player::getName)
                .filter(n -> n.toLowerCase(Locale.ROOT).startsWith(typed)).toList();
    }
}
