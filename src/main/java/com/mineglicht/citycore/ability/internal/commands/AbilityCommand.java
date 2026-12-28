package com.mineglicht.citycore.ability.internal.commands;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

import com.mineglicht.citycore.ability.api.AbilityContext;
import com.mineglicht.citycore.ability.api.CastResult;
import com.mineglicht.citycore.ability.internal.AbilityCatalog;
import com.mineglicht.citycore.ability.internal.AbilityServiceImpl;
import com.mineglicht.citycore.core.admin.AdminPermission;
import com.mineglicht.citycore.core.command.SubCommand;
import com.mineglicht.citycore.core.message.MessageService;

/**
 * /cc ability [habilidad]: para probar las habilidades sin Gólem ni infectados.
 * Quien lo usa es quien la lanza; el objetivo es la criatura a la que mira (si hay)
 * y enemigo es cualquier otra criatura viva. No espera el enfriamiento.
 * Sin argumento, lista las habilidades disponibles.
 */
public class AbilityCommand implements SubCommand {

    private final AbilityServiceImpl abilities;
    private final AbilityCatalog catalog;
    private final MessageService messages;

    public AbilityCommand(AbilityServiceImpl abilities, AbilityCatalog catalog, MessageService messages) {
        this.abilities = abilities;
        this.catalog = catalog;
        this.messages = messages;
    }

    @Override
    public String getName() {
        return "ability";
    }

    @Override
    public String getPermission() {
        return AdminPermission.admin("ability");
    }

    @Override
    public String getUsage() {
        return "[habilidad]";
    }

    @Override
    public String getDescription() {
        return "Prueba una habilidad del catálogo";
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        if (args.length == 0) {
            List<String> ids = List.copyOf(catalog.ids());
            messages.send(sender, "ability.list", "count", ids.size(),
                    "abilities", ids.isEmpty() ? "—" : String.join(", ", ids));
            return;
        }
        if (!(sender instanceof Player player)) {
            messages.send(sender, "command.player-only");
            return;
        }
        String id = args[0].toLowerCase(Locale.ROOT);
        UUID self = player.getUniqueId();
        Entity looked = player.getTargetEntity(catalog.testTargetRange());
        LivingEntity target = looked instanceof LivingEntity living ? living : null;
        AbilityContext context = new AbilityContext(player, target, null,
                e -> e instanceof LivingEntity && !e.getUniqueId().equals(self));
        CastResult result = abilities.castIgnoringCooldown(id, context);
        switch (result) {
            case CAST -> messages.send(sender, "ability.cast", "ability", id,
                    "target", target == null ? "—" : target.getName());
            case UNKNOWN -> messages.send(sender, "ability.unknown", "ability", id);
            default -> messages.send(sender, "ability.failed", "ability", id);
        }
    }

    @Override
    public List<String> suggest(CommandSender sender, String[] args) {
        if (args.length != 1) {
            return List.of();
        }
        String typed = args[0].toLowerCase(Locale.ROOT);
        return catalog.ids().stream().filter(id -> id.startsWith(typed)).toList();
    }
}
