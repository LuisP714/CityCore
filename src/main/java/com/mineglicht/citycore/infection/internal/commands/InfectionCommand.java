package com.mineglicht.citycore.infection.internal.commands;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.stream.Stream;

import org.bukkit.Location;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import com.mineglicht.citycore.core.admin.AdminPermission;
import com.mineglicht.citycore.core.command.SubCommand;
import com.mineglicht.citycore.core.message.MessageService;
import com.mineglicht.citycore.infection.internal.InfectionSettings;
import com.mineglicht.citycore.infection.internal.InfectionSettings.Chances;
import com.mineglicht.citycore.infection.internal.InfectionSpawnListener;
import com.mineglicht.citycore.infection.internal.ThreatCalculator.Threat;
import com.mineglicht.citycore.infection.internal.TierApplier;

/**
 * /cc infection: para probar y ajustar la infección (admin).
 *   /cc infection threat               tu puntuación de amenaza donde estás, por partes, y sus probabilidades
 *   /cc infection spawn &lt;tier&gt; [mob]   hace aparecer delante de ti un infectado de ese tier
 */
public class InfectionCommand implements SubCommand {

    /** Bloques delante del jugador donde aparece el mob de prueba (posición, no un valor de juego). */
    private static final double SPAWN_AHEAD = 3;

    private final Supplier<InfectionSettings> settings;
    private final InfectionSpawnListener spawns;
    private final TierApplier applier;
    private final MessageService messages;

    public InfectionCommand(Supplier<InfectionSettings> settings, InfectionSpawnListener spawns, TierApplier applier,
                            MessageService messages) {
        this.settings = settings;
        this.spawns = spawns;
        this.applier = applier;
        this.messages = messages;
    }

    @Override
    public String getName() {
        return "infection";
    }

    @Override
    public String getPermission() {
        return AdminPermission.admin("infection");
    }

    @Override
    public String getUsage() {
        return "threat | spawn <tier> [mob]";
    }

    @Override
    public String getDescription() {
        return "Prueba la infección: amenaza donde estás e infectados de prueba";
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            messages.send(sender, "command.player-only");
            return;
        }
        String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "threat" -> threat(player);
            case "spawn" -> spawn(player, args);
            default -> messages.send(sender, "command.usage", "command", getName(), "usage", getUsage());
        }
    }

    private void threat(Player player) {
        InfectionSettings values = settings.get();
        if (!values.worlds().contains(player.getWorld().getName())) {
            messages.send(player, "infection.world-off", "world", player.getWorld().getName());
            return;
        }
        Optional<Threat> threat = spawns.threatAt(values, player.getLocation(), player);
        if (threat.isEmpty()) {
            messages.send(player, "infection.in-city");
            return;
        }
        Threat t = threat.get();
        messages.send(player, "infection.threat", "city", t.city(), "jp", t.jp(), "group", t.group(),
                "total", t.total(), "max", values.maxScore());
        Chances chances = values.chances().floorEntry(t.total()).getValue();
        double normal = 100 - chances.tier1() - chances.tier2() - chances.tier3();
        messages.send(player, "infection.chances", "normal", format(normal), "tier1", format(chances.tier1()),
                "tier2", format(chances.tier2()), "tier3", format(chances.tier3()));
    }

    private void spawn(Player player, String[] args) {
        InfectionSettings values = settings.get();
        int tier;
        try {
            tier = args.length < 2 ? 0 : Integer.parseInt(args[1]);
        } catch (NumberFormatException e) {
            tier = 0;
        }
        if (tier < 1 || tier > InfectionSettings.MAX_TIER) {
            messages.send(player, "infection.invalid-tier", "max", InfectionSettings.MAX_TIER);
            return;
        }
        EntityType type = args.length < 3 ? values.mobs().iterator().next() : parse(args[2]);
        if (type == null || !values.mobs().contains(type)) {
            messages.send(player, "infection.invalid-mob", "mob", args.length < 3 ? "?" : args[2]);
            return;
        }
        Vector ahead = player.getLocation().getDirection().setY(0);
        if (ahead.lengthSquared() < 1.0E-4) {
            ahead = new Vector(1, 0, 0);
        }
        Location at = player.getLocation().add(ahead.normalize().multiply(SPAWN_AHEAD));
        int chosen = tier;
        // Origen CUSTOM: el listener de apariciones naturales no lo toca.
        player.getWorld().spawn(at, type.getEntityClass().asSubclass(LivingEntity.class),
                mob -> applier.apply(mob, chosen));
        messages.send(player, "infection.spawned", "tier", tier, "mob", type.name().toLowerCase(Locale.ROOT));
    }

    private static EntityType parse(String name) {
        try {
            return EntityType.valueOf(name.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static String format(double percent) {
        return percent == Math.rint(percent) ? String.valueOf((long) percent) : String.valueOf(percent);
    }

    @Override
    public List<String> suggest(CommandSender sender, String[] args) {
        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        Stream<String> options;
        if (args.length == 1) {
            options = Stream.of("threat", "spawn");
        } else if (args.length == 2 && args[0].equalsIgnoreCase("spawn")) {
            options = Stream.of("1", "2", "3");
        } else if (args.length == 3 && args[0].equalsIgnoreCase("spawn")) {
            options = settings.get().mobs().stream().map(t -> t.name().toLowerCase(Locale.ROOT));
        } else {
            return List.of();
        }
        return options.filter(o -> o.startsWith(typed)).toList();
    }
}
