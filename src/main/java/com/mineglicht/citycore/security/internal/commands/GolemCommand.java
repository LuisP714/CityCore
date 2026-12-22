package com.mineglicht.citycore.security.internal.commands;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import com.mineglicht.citycore.cities.api.City;
import com.mineglicht.citycore.cities.api.CityService;
import com.mineglicht.citycore.core.admin.AdminPermission;
import com.mineglicht.citycore.core.admin.AuditLog;
import com.mineglicht.citycore.core.command.SubCommand;
import com.mineglicht.citycore.core.message.MessageService;
import com.mineglicht.citycore.security.internal.golem.GolemFactory;
import com.mineglicht.citycore.security.internal.golem.GolemManager;
import com.mineglicht.citycore.security.internal.siege.SiegeManager;

import net.kyori.adventure.text.Component;

/**
 * Administración de los Gólems (paso 5.7), con citycore.admin.golems:
 *   /cc golems &lt;ciudad&gt;            lista: número, estado, vida y sitio
 *   /cc golems &lt;ciudad&gt; move       el principal a tu posición y los secundarios en círculo
 *   /cc golems &lt;ciudad&gt; respawn    repone ya los que falten y cura a los vivos
 *
 * move y respawn se rechazan con un asedio o una vulnerabilidad en curso (si no, se podría
 * resucitar al principal en mitad del combate). Quedan en el registro de auditoría.
 */
public class GolemCommand implements SubCommand {

    private static final List<String> OPERATIONS = List.of("move", "respawn");

    private final GolemManager golems;
    private final CityService cities;
    private final SiegeManager sieges;
    private final AuditLog audit;
    private final MessageService messages;

    public GolemCommand(GolemManager golems, CityService cities, SiegeManager sieges, AuditLog audit,
                        MessageService messages) {
        this.golems = golems;
        this.cities = cities;
        this.sieges = sieges;
        this.audit = audit;
        this.messages = messages;
    }

    @Override
    public String getName() {
        return "golems";
    }

    @Override
    public String getPermission() {
        return AdminPermission.admin("golems");
    }

    @Override
    public String getUsage() {
        return "<ciudad> [move | respawn]";
    }

    @Override
    public String getDescription() {
        return "Lista, recoloca o repone los Gólems de una ciudad";
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        if (args.length == 0) {
            messages.send(sender, "command.usage", "command", getName(), "usage", getUsage());
            return;
        }
        Optional<City> found = cities.getCityByKey(args[0].toLowerCase(Locale.ROOT));
        if (found.isEmpty()) {
            messages.send(sender, "city.unknown-key", "key", args[0]);
            return;
        }
        City city = found.get();
        if (args.length == 1) {
            list(sender, city);
            return;
        }
        switch (args[1].toLowerCase(Locale.ROOT)) {
            case "move" -> move(sender, city);
            case "respawn" -> respawn(sender, city);
            default -> messages.send(sender, "command.usage", "command", getName(), "usage", getUsage());
        }
    }

    private void list(CommandSender sender, City city) {
        List<GolemManager.GolemInfo> infos = golems.describe(city.id());
        if (infos.isEmpty()) {
            messages.send(sender, "golems.none", "city", city.name());
            return;
        }
        messages.send(sender, "golems.header", "city", city.name(), "count", infos.size());
        for (GolemManager.GolemInfo info : infos) {
            Component golem = info.slot() == GolemFactory.MAIN_SLOT
                    ? messages.get("golems.main")
                    : messages.get("golems.secondary", "slot", info.slot());
            String position = info.home().describe();
            switch (info.state()) {
                case ALIVE -> messages.send(sender, "golems.alive", "golem", golem,
                        "health", (long) Math.ceil(info.health()), "max", (long) Math.ceil(info.maxHealth()),
                        "position", position);
                case UNLOADED -> messages.send(sender, "golems.unloaded", "golem", golem, "position", position);
                case DEAD -> messages.send(sender, "golems.dead", "golem", golem, "position", position);
            }
        }
    }

    private void move(CommandSender sender, City city) {
        if (!(sender instanceof Player player)) {
            messages.send(sender, "command.player-only");
            return;
        }
        if (!canChange(sender, city)) {
            return;
        }
        int count = golems.move(city, player.getLocation());
        messages.send(sender, "golems.moved", "city", city.name(), "count", count);
        audit.record(sender, "golems.move", "ciudad=" + city.key() + " posicion="
                + player.getWorld().getName() + " " + player.getLocation().getBlockX() + ","
                + player.getLocation().getBlockY() + "," + player.getLocation().getBlockZ());
    }

    private void respawn(CommandSender sender, City city) {
        if (!canChange(sender, city)) {
            return;
        }
        int created = golems.respawnNow(city);
        messages.send(sender, "golems.respawned", "city", city.name(), "count", created);
        audit.record(sender, "golems.respawn", "ciudad=" + city.key() + " repuestos=" + created);
    }

    /** No con la ciudad en eliminación, ni con un asedio o una vulnerabilidad en curso. */
    private boolean canChange(CommandSender sender, City city) {
        if (city.pendingDeletion()) {
            messages.send(sender, "city.being-deleted", "city", city.name());
            return false;
        }
        SiegeManager.Phase phase = sieges.status(city.id()).phase();
        if (phase == SiegeManager.Phase.SIEGE || phase == SiegeManager.Phase.VULNERABLE) {
            messages.send(sender, "golems.busy", "city", city.name());
            return false;
        }
        return true;
    }

    @Override
    public List<String> suggest(CommandSender sender, String[] args) {
        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        List<String> options = new ArrayList<>();
        if (args.length == 1) {
            cities.getCities().forEach(c -> options.add(c.key()));
        } else if (args.length == 2) {
            options.addAll(OPERATIONS);
        }
        return options.stream().filter(o -> o.startsWith(typed)).toList();
    }
}
