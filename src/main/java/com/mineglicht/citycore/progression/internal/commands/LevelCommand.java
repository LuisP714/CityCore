package com.mineglicht.citycore.progression.internal.commands;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Stream;

import org.bukkit.Server;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import com.mineglicht.citycore.cities.api.City;
import com.mineglicht.citycore.cities.api.CityService;
import com.mineglicht.citycore.cities.api.CityState;
import com.mineglicht.citycore.citizenship.api.CitizenshipService;
import com.mineglicht.citycore.core.admin.AdminPermission;
import com.mineglicht.citycore.core.admin.AuditLog;
import com.mineglicht.citycore.core.command.SubCommand;
import com.mineglicht.citycore.core.message.MessageService;
import com.mineglicht.citycore.progression.internal.CityLevelServiceImpl;
import com.mineglicht.citycore.progression.internal.LevelUpService;
import com.mineglicht.citycore.progression.internal.LevelUpService.Progress;
import com.mineglicht.citycore.progression.internal.LevelUpService.Result;

/**
 * /cc level: nivel de las ciudades (comando temporal hasta el menú del paso 10).
 *   /cc level [ciudad]               nivel y requisitos del siguiente (citycore.level, todos)
 *   /cc level up                     sube tu ciudad un nivel (solo ciudadanos, su ciudad)
 *   /cc level set &lt;ciudad&gt; &lt;nivel&gt;   un admin fija el nivel, sin requisitos ni cobro (citycore.admin.level)
 *
 * "up" y "set" no pueden usarse como clave de ciudad en este comando.
 */
public class LevelCommand implements SubCommand {

    static final String ADMIN_PERMISSION = AdminPermission.admin("level");

    private final LevelUpService levelUp;
    private final CityLevelServiceImpl levels;
    private final Supplier<Optional<CityService>> cities;
    private final Supplier<Optional<CitizenshipService>> citizenship;
    private final Server server;
    private final AuditLog audit;
    private final MessageService messages;
    private final Logger logger;

    /** @param cities y citizenship se piden en cada uso (el módulo de ciudades depende de este) */
    public LevelCommand(LevelUpService levelUp, CityLevelServiceImpl levels, Supplier<Optional<CityService>> cities,
                        Supplier<Optional<CitizenshipService>> citizenship, Server server, AuditLog audit,
                        MessageService messages, Logger logger) {
        this.levelUp = levelUp;
        this.levels = levels;
        this.cities = cities;
        this.citizenship = citizenship;
        this.server = server;
        this.audit = audit;
        this.messages = messages;
        this.logger = logger;
    }

    @Override
    public String getName() {
        return "level";
    }

    @Override
    public String getPermission() {
        return AdminPermission.player("level");
    }

    @Override
    public String getUsage() {
        return "[ciudad | up | set <ciudad> <nivel>]";
    }

    @Override
    public String getDescription() {
        return "Nivel de la ciudad y requisitos para subir";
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
                    messages.send(sender, "level.not-citizen");
                    return;
                }
                showStatus(sender, own.get());
            }
            default -> {
                Optional<City> city = findCity(args[0]);
                if (city.isEmpty()) {
                    messages.send(sender, "city.unknown-key", "key", args[0]);
                    return;
                }
                showStatus(sender, city.get());
            }
        }
    }

    // ---------- /cc level [ciudad] ----------

    private void showStatus(CommandSender sender, City city) {
        int level = levels.getLevel(city.id());
        int max = levelUp.maxLevel();
        messages.send(sender, "level.status", "city", city.name(), "level", level, "max", max);
        messages.send(sender, "level.golem", "golem", levelUp.maxGolemLevel(level));
        if (level >= max) {
            messages.send(sender, "level.at-max");
            return;
        }
        if (levelUp.cost(level + 1).isEmpty()) {
            messages.send(sender, "level.no-cost", "level", level + 1);
            return;
        }
        levelUp.progress(city.id()).whenComplete((progress, error) -> {
            if (error != null) {
                logger.log(Level.SEVERE, "Progresión: no se pudieron calcular los requisitos de " + city.name()
                        + ".", error);
                messages.send(sender, "level.error");
                return;
            }
            showProgress(sender, city, progress);
        });
    }

    private void showProgress(CommandSender sender, City city, Progress progress) {
        messages.send(sender, "level.next", "level", progress.nextLevel());
        int golemNow = levelUp.maxGolemLevel(progress.nextLevel() - 1);
        int golemNext = levelUp.maxGolemLevel(progress.nextLevel());
        if (golemNext > golemNow) {
            messages.send(sender, "level.unlocks-golem", "golem", golemNext);
        }
        boolean active = city.state() == CityState.ACTIVE && !city.pendingDeletion();
        if (active) {
            messages.send(sender, "level.state-ok");
        } else {
            messages.send(sender, "level.state-missing", "state", city.state().getDisplayName());
        }
        if (progress.fundsMet()) {
            messages.send(sender, "level.cost-ok", "cost", progress.cost(), "fund", progress.fund());
        } else {
            messages.send(sender, "level.cost-missing", "cost", progress.cost(), "fund", progress.fund());
        }
        if (progress.requirement().none()) {
            messages.send(sender, "level.jp-none");
        } else if (progress.jpMet()) {
            messages.send(sender, "level.jp-ok", jpPlaceholders(progress));
        } else {
            messages.send(sender, "level.jp-missing", jpPlaceholders(progress));
        }
        if (active && progress.fundsMet() && progress.jpMet() && isCitizenOf(sender, city)) {
            messages.send(sender, "level.can-level-up");
        }
    }

    private static Object[] jpPlaceholders(Progress progress) {
        return new Object[] {"qualifying", progress.qualifying(), "required", progress.required(),
                "min", progress.requirement().minJp(), "active", progress.active()};
    }

    // ---------- /cc level up ----------

    private void up(CommandSender sender) {
        Optional<City> own = ownCity(sender);
        if (own.isEmpty()) {
            messages.send(sender, "level.not-citizen");
            return;
        }
        City city = own.get();
        levelUp.levelUp(city.id()).whenComplete((result, error) -> {
            if (error != null) {
                logger.log(Level.SEVERE, "Progresión: error al subir de nivel " + city.name() + ".", error);
                messages.send(sender, "level.error");
                return;
            }
            report(sender, city, result);
        });
    }

    private void report(CommandSender sender, City city, Result result) {
        if (result.success()) {
            announce(city, result.level(), sender.getName());
            return;
        }
        Progress progress = result.progress();
        switch (result.failure()) {
            case CITY_NOT_FOUND -> messages.send(sender, "level.not-citizen");
            case BEING_DELETED -> messages.send(sender, "city.being-deleted", "city", city.name());
            case NOT_ACTIVE -> messages.send(sender, "level.not-active", "city", city.name(),
                    "state", result.city().state().getDisplayName());
            case MAX_LEVEL -> messages.send(sender, "level.at-max");
            case NO_COST -> messages.send(sender, "level.no-cost", "level", result.level() + 1);
            case IN_PROGRESS -> messages.send(sender, "level.in-progress");
            case CHANGED -> messages.send(sender, "level.changed");
            case JP_MISSING -> messages.send(sender, "level.jp-missing", jpPlaceholders(progress));
            case INSUFFICIENT_FUNDS -> messages.send(sender, "level.cost-missing", "cost", progress.cost(),
                    "fund", progress.fund());
            case ERROR -> messages.send(sender, "level.error");
        }
    }

    /** Aviso a los ciudadanos conectados (y a quien la subió). */
    private void announce(City city, int level, String by) {
        Stream<UUID> citizens = citizenship.get().map(s -> s.getCitizens(city.id()).stream()).orElse(Stream.empty());
        citizens.map(server::getPlayer).filter(p -> p != null)
                .forEach(p -> messages.send(p, "level.leveled-up", "city", city.name(), "level", level, "player", by));
    }

    // ---------- /cc level set <ciudad> <nivel> ----------

    private void set(CommandSender sender, String[] args) {
        if (!sender.hasPermission(ADMIN_PERMISSION)) {
            messages.send(sender, "command.no-permission", "command", getName() + " set");
            return;
        }
        if (args.length < 3) {
            messages.send(sender, "command.usage", "command", getName(), "usage", getUsage());
            return;
        }
        Optional<City> found = findCity(args[1]);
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
        Optional<LevelUpService.Failure> failure = levelUp.setLevel(city.id(), level);
        if (failure.isEmpty()) {
            messages.send(sender, "level.set", "city", city.name(), "level", level);
            audit.record(sender, "level.set", "ciudad=" + city.name() + " nivel=" + level + " antes=" + old);
            return;
        }
        switch (failure.get()) {
            case BEING_DELETED -> messages.send(sender, "city.being-deleted", "city", city.name());
            case IN_PROGRESS -> messages.send(sender, "level.in-progress");
            case CITY_NOT_FOUND -> messages.send(sender, "city.unknown-key", "key", args[1]);
            default -> messages.send(sender, "level.invalid-level", "max", levelUp.maxLevel());
        }
    }

    // ---------- Utilidades ----------

    private Optional<City> ownCity(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            return Optional.empty();
        }
        return cities.get().flatMap(service -> service.getCityByPlayer(player.getUniqueId()));
    }

    private boolean isCitizenOf(CommandSender sender, City city) {
        return ownCity(sender).map(own -> own.id().equals(city.id())).orElse(false);
    }

    private Optional<City> findCity(String key) {
        return cities.get().flatMap(service -> service.getCityByKey(key));
    }

    @Override
    public List<String> suggest(CommandSender sender, String[] args) {
        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        Stream<String> options;
        if (args.length == 1) {
            Stream<String> keys = cityKeys();
            options = sender.hasPermission(ADMIN_PERMISSION)
                    ? Stream.concat(Stream.of("up", "set"), keys)
                    : Stream.concat(Stream.of("up"), keys);
        } else if (args.length == 2 && args[0].equalsIgnoreCase("set") && sender.hasPermission(ADMIN_PERMISSION)) {
            options = cityKeys();
        } else {
            return List.of();
        }
        return options.filter(o -> o.toLowerCase(Locale.ROOT).startsWith(typed)).toList();
    }

    private Stream<String> cityKeys() {
        return cities.get().stream().flatMap(service -> service.getCities().stream()).map(City::key);
    }
}
