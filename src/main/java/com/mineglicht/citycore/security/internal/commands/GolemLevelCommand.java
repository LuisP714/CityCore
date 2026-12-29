package com.mineglicht.citycore.security.internal.commands;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Stream;

import org.bukkit.Server;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import com.mineglicht.citycore.cities.api.City;
import com.mineglicht.citycore.cities.api.CityService;
import com.mineglicht.citycore.core.admin.AdminPermission;
import com.mineglicht.citycore.core.admin.AuditLog;
import com.mineglicht.citycore.core.command.SubCommand;
import com.mineglicht.citycore.core.message.MessageService;
import com.mineglicht.citycore.economy.api.EconomyService;
import com.mineglicht.citycore.security.api.GolemUpgrade;
import com.mineglicht.citycore.security.internal.golem.GolemLevelManager;
import com.mineglicht.citycore.security.internal.golem.GolemLevels;

/**
 * /cc golem: nivel del Gólem de las ciudades (paso 9.1; comando temporal hasta el
 * menú de ciudad del paso 10.3):
 *   /cc golem [ciudad]               nivel, valores y qué falta para mejorar (citycore.golem, todos)
 *   /cc golem up                     mejora el Gólem de tu ciudad con su fondo (solo ciudadanos)
 *   /cc golem set &lt;ciudad&gt; &lt;nivel&gt;   un admin fija el nivel, sin coste (citycore.admin.golem)
 *
 * No confundir con /cc golems (administración: lista, recolocar, reponer).
 * "up" y "set" no pueden usarse como clave de ciudad en este comando.
 */
public class GolemLevelCommand implements SubCommand {

    static final String ADMIN_PERMISSION = AdminPermission.admin("golem");

    private final GolemLevelManager levels;
    private final CityService cities;
    private final EconomyService economy;
    private final Server server;
    private final AuditLog audit;
    private final MessageService messages;

    public GolemLevelCommand(GolemLevelManager levels, CityService cities, EconomyService economy, Server server,
                             AuditLog audit, MessageService messages) {
        this.levels = levels;
        this.cities = cities;
        this.economy = economy;
        this.server = server;
        this.audit = audit;
        this.messages = messages;
    }

    @Override
    public String getName() {
        return "golem";
    }

    @Override
    public String getPermission() {
        return AdminPermission.player("golem");
    }

    @Override
    public String getUsage() {
        return "[ciudad | up | set <ciudad> <nivel>]";
    }

    @Override
    public String getDescription() {
        return "Nivel del Gólem de la ciudad y mejorarlo";
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        String first = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        switch (first) {
            case "up" -> up(sender);
            case "set" -> set(sender, args);
            case "" -> {
                Optional<City> own = ownCity(sender);
                if (own.isEmpty()) {
                    messages.send(sender, "golem-level.not-citizen");
                    return;
                }
                showStatus(sender, own.get());
            }
            default -> {
                Optional<City> city = cities.getCityByKey(first);
                if (city.isEmpty()) {
                    messages.send(sender, "city.unknown-key", "key", args[0]);
                    return;
                }
                showStatus(sender, city.get());
            }
        }
    }

    // ---------- /cc golem [ciudad] ----------

    private void showStatus(CommandSender sender, City city) {
        GolemUpgrade check = levels.check(city.id());
        messages.send(sender, "golem-level.status", "city", city.name(), "level", check.level(),
                "max", levels.maxLevel());
        messages.send(sender, "golem-level.stats", statsPlaceholders(levels.stats(city.id())));
        messages.send(sender, "golem-level.allowed", "allowed", check.maxAllowed());
        if (check.nextLevel() == 0) {
            if (check.blocker() == GolemUpgrade.Blocker.MAX_LEVEL) {
                messages.send(sender, "golem-level.at-max");
            } else {
                sendBlocker(sender, city, check);
            }
            return;
        }
        messages.send(sender, "golem-level.next", "level", check.nextLevel());
        messages.send(sender, "golem-level.next-stats", statsPlaceholders(levels.statsOf(check.nextLevel())));
        if (check.possible()) {
            messages.send(sender, "golem-level.cost-ok", "cost", check.cost(), "fund", economy.getBalance(city.id()));
            if (isCitizenOf(sender, city)) {
                messages.send(sender, "golem-level.can-upgrade");
            }
        } else {
            sendBlocker(sender, city, check);
        }
    }

    private static Object[] statsPlaceholders(GolemLevels.Stats stats) {
        return new Object[] {"main", format(stats.mainHealth()), "count", stats.secondaryCount(),
                "secondary", format(stats.secondaryHealth())};
    }

    /** 200.0 → "200"; 150.5 → "150.5". */
    private static String format(double value) {
        return value == Math.rint(value) ? Long.toString((long) value) : Double.toString(value);
    }

    /** Una línea con el motivo por el que no se puede mejorar. */
    private void sendBlocker(CommandSender sender, City city, GolemUpgrade check) {
        switch (check.blocker()) {
            case CITY_NOT_FOUND -> messages.send(sender, "golem-level.not-citizen");
            case BEING_DELETED -> messages.send(sender, "city.being-deleted", "city", city.name());
            case MAX_LEVEL -> messages.send(sender, "golem-level.at-max");
            case CITY_LEVEL_TOO_LOW -> messages.send(sender, "golem-level.blocked.city-level",
                    "allowed", check.maxAllowed());
            case NO_COST -> messages.send(sender, "golem-level.blocked.no-cost", "level", check.nextLevel());
            case NOT_ACTIVE -> messages.send(sender, "golem-level.blocked.not-active",
                    "state", city.state().getDisplayName());
            case INSUFFICIENT_FUNDS -> messages.send(sender, "golem-level.blocked.funds", "cost", check.cost(),
                    "fund", economy.getBalance(city.id()));
            case ERROR -> messages.send(sender, "golem-level.error");
        }
    }

    // ---------- /cc golem up ----------

    private void up(CommandSender sender) {
        Optional<City> own = ownCity(sender);
        if (own.isEmpty()) {
            messages.send(sender, "golem-level.not-citizen");
            return;
        }
        City city = own.get();
        GolemUpgrade result = levels.upgrade(city.id());
        if (!result.possible()) {
            messages.send(sender, "golem-level.cannot", "city", city.name());
            // El estado actual de la ciudad, por si cambió (para el mensaje de NOT_ACTIVE).
            sendBlocker(sender, cities.getCity(city.id()).orElse(city), result);
            return;
        }
        // Aviso a los ciudadanos conectados de esa ciudad (y a quien la mejoró, que es uno de ellos).
        for (Player player : server.getOnlinePlayers()) {
            boolean citizen = cities.getCityByPlayer(player.getUniqueId())
                    .map(c -> c.id().equals(city.id())).orElse(false);
            if (citizen) {
                messages.send(player, "golem-level.upgraded", "player", sender.getName(), "city", city.name(),
                        "level", result.level(), "cost", result.cost());
            }
        }
    }

    // ---------- /cc golem set <ciudad> <nivel> ----------

    private void set(CommandSender sender, String[] args) {
        if (!sender.hasPermission(ADMIN_PERMISSION)) {
            messages.send(sender, "command.no-permission", "command", getName() + " set");
            return;
        }
        if (args.length < 3) {
            messages.send(sender, "command.usage", "command", getName(), "usage", getUsage());
            return;
        }
        Optional<City> found = cities.getCityByKey(args[1].toLowerCase(Locale.ROOT));
        if (found.isEmpty()) {
            messages.send(sender, "city.unknown-key", "key", args[1]);
            return;
        }
        City city = found.get();
        int level;
        try {
            level = Integer.parseInt(args[2]);
        } catch (NumberFormatException e) {
            level = 0; // no válido: lo rechaza setLevel
        }
        int old = levels.getLevel(city.id());
        Optional<GolemLevelManager.SetFailure> failure = levels.setLevel(city.id(), level);
        if (failure.isEmpty()) {
            messages.send(sender, "golem-level.set", "city", city.name(), "level", level);
            audit.record(sender, "golem.set", "ciudad=" + city.name() + " nivel=" + level + " antes=" + old);
            return;
        }
        switch (failure.get()) {
            case CITY_NOT_FOUND -> messages.send(sender, "city.unknown-key", "key", args[1]);
            case BEING_DELETED -> messages.send(sender, "city.being-deleted", "city", city.name());
            case BUSY -> messages.send(sender, "golem-level.busy", "city", city.name());
            case INVALID_LEVEL -> messages.send(sender, "golem-level.invalid-level",
                    "max", levels.maxSettable(city.id()));
        }
    }

    // ---------- Utilidades ----------

    private Optional<City> ownCity(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            return Optional.empty();
        }
        return cities.getCityByPlayer(player.getUniqueId());
    }

    private boolean isCitizenOf(CommandSender sender, City city) {
        return ownCity(sender).map(own -> own.id().equals(city.id())).orElse(false);
    }

    @Override
    public List<String> suggest(CommandSender sender, String[] args) {
        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        Stream<String> options;
        Stream<String> keys = cities.getCities().stream().map(City::key);
        if (args.length == 1) {
            options = sender.hasPermission(ADMIN_PERMISSION)
                    ? Stream.concat(Stream.of("up", "set"), keys)
                    : Stream.concat(Stream.of("up"), keys);
        } else if (args.length == 2 && args[0].equalsIgnoreCase("set") && sender.hasPermission(ADMIN_PERMISSION)) {
            options = keys;
        } else {
            return List.of();
        }
        return options.filter(o -> o.toLowerCase(Locale.ROOT).startsWith(typed)).toList();
    }
}
