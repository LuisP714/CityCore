package com.mineglicht.citycore.items.internal.commands;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

import org.bukkit.Server;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import com.mineglicht.citycore.core.admin.AdminPermission;
import com.mineglicht.citycore.core.admin.AuditLog;
import com.mineglicht.citycore.core.command.SubCommand;
import com.mineglicht.citycore.core.message.MessageService;
import com.mineglicht.citycore.items.api.CustomItems;

/**
 * /cc give &lt;ítem&gt; [cantidad] [jugador]: entrega un ítem de items.yml (paso 8.1), con
 * citycore.admin.give. Sin jugador, a quien lo escribe (desde la consola hay que indicarlo).
 * Lo que no cabe en el inventario cae a los pies del jugador. Queda en la auditoría.
 */
public class GiveCommand implements SubCommand {

    private final CustomItems items;
    private final Server server;
    private final AuditLog audit;
    private final MessageService messages;

    public GiveCommand(CustomItems items, Server server, AuditLog audit, MessageService messages) {
        this.items = items;
        this.server = server;
        this.audit = audit;
        this.messages = messages;
    }

    @Override
    public String getName() {
        return "give";
    }

    @Override
    public String getPermission() {
        return AdminPermission.admin("give");
    }

    @Override
    public String getUsage() {
        return "<ítem> [cantidad] [jugador]";
    }

    @Override
    public String getDescription() {
        return "Entrega un ítem personalizado de items.yml";
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        if (args.length == 0) {
            messages.send(sender, "command.usage", "command", getName(), "usage", getUsage());
            return;
        }
        String id = args[0].toLowerCase(Locale.ROOT);
        Optional<ItemStack> sample = items.create(id, 1);
        if (sample.isEmpty()) {
            messages.send(sender, "give.unknown-item", "item", args[0], "items", String.join(", ", items.ids()));
            return;
        }

        Player target;
        if (args.length >= 3) {
            target = server.getPlayerExact(args[2]);
            if (target == null) {
                messages.send(sender, "give.player-offline", "player", args[2]);
                return;
            }
        } else if (sender instanceof Player player) {
            target = player;
        } else {
            messages.send(sender, "give.need-player");
            return;
        }

        // Como mucho, un inventario lleno de ese ítem (evita crear miles de pilas por un error al escribir).
        int perStack = sample.get().getMaxStackSize();
        int max = target.getInventory().getStorageContents().length * perStack;
        int amount = 1;
        if (args.length >= 2) {
            try {
                amount = Integer.parseInt(args[1]);
            } catch (NumberFormatException e) {
                amount = 0; // no válido
            }
        }
        if (amount < 1 || amount > max) {
            messages.send(sender, "give.invalid-amount", "max", max);
            return;
        }

        int dropped = 0;
        for (int left = amount; left > 0; left -= perStack) {
            ItemStack stack = items.create(id, Math.min(left, perStack)).orElseThrow();
            Map<Integer, ItemStack> rest = target.getInventory().addItem(stack);
            for (ItemStack extra : rest.values()) {
                target.getWorld().dropItemNaturally(target.getLocation(), extra);
                dropped += extra.getAmount();
            }
        }
        messages.send(sender, "give.given", "amount", amount, "item", id, "player", target.getName());
        if (dropped > 0) {
            messages.send(sender, "give.dropped", "amount", dropped);
        }
        audit.record(sender, "give", "item=" + id + " cantidad=" + amount + " jugador=" + target.getName());
    }

    @Override
    public List<String> suggest(CommandSender sender, String[] args) {
        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        Stream<String> options;
        if (args.length == 1) {
            options = items.ids().stream();
        } else if (args.length == 3) {
            options = server.getOnlinePlayers().stream().map(Player::getName);
        } else {
            return List.of();
        }
        return options.filter(o -> o.toLowerCase(Locale.ROOT).startsWith(typed)).toList();
    }
}
