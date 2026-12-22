package com.mineglicht.citycore.security.internal.commands;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.bukkit.Location;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import com.mineglicht.citycore.cities.api.City;
import com.mineglicht.citycore.cities.api.CityService;
import com.mineglicht.citycore.cities.territory.api.TerritoryService;
import com.mineglicht.citycore.core.admin.AdminPermission;
import com.mineglicht.citycore.core.command.SubCommand;
import com.mineglicht.citycore.core.message.MessageService;
import com.mineglicht.citycore.security.internal.siege.SiegeManager;

import net.kyori.adventure.text.Component;

/**
 * /cc siege [clave] (paso 5.7), para todos (citycore.siege): en qué fase del ciclo del
 * asedio está una ciudad y cuánto le queda. Sin clave, la ciudad en la que estás.
 */
public class SiegeCommand implements SubCommand {

    private final SiegeManager sieges;
    private final CityService cities;
    private final TerritoryService territories;
    private final MessageService messages;

    public SiegeCommand(SiegeManager sieges, CityService cities, TerritoryService territories,
                        MessageService messages) {
        this.sieges = sieges;
        this.cities = cities;
        this.territories = territories;
        this.messages = messages;
    }

    @Override
    public String getName() {
        return "siege";
    }

    @Override
    public String getPermission() {
        return AdminPermission.player("siege");
    }

    @Override
    public String getUsage() {
        return "[ciudad]";
    }

    @Override
    public String getDescription() {
        return "Estado del asedio de una ciudad";
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        Optional<City> city = findCity(sender, args);
        if (city.isEmpty()) {
            return;
        }
        SiegeManager.Status status = sieges.status(city.get().id());
        String name = city.get().name();
        String time = status.remaining().map(SiegeCommand::formatTime).orElse("-");
        switch (status.phase()) {
            case SIEGE -> messages.send(sender, "siege.status.siege", "city", name, "time", time);
            case VULNERABLE -> messages.send(sender, "siege.status.vulnerable", "city", name, "time", time);
            case RECOVERING -> messages.send(sender, "siege.status.recovering", "city", name, "time", time);
            case NONE -> messages.send(sender, "siege.status.none", "city", name, "state", stateName(city.get()));
        }
    }

    /** La ciudad de la clave o, sin clave, la ciudad en la que está el jugador. Avisa si no hay. */
    private Optional<City> findCity(CommandSender sender, String[] args) {
        if (args.length > 0) {
            Optional<City> city = cities.getCityByKey(args[0].toLowerCase(Locale.ROOT));
            if (city.isEmpty()) {
                messages.send(sender, "city.unknown-key", "key", args[0]);
            }
            return city;
        }
        if (!(sender instanceof Player player)) {
            messages.send(sender, "command.player-only");
            return Optional.empty();
        }
        Location at = player.getLocation();
        Optional<City> city = territories.getCityAt(at.getWorld().getName(), at.getBlockX(), at.getBlockZ())
                .flatMap(cities::getCity);
        if (city.isEmpty()) {
            messages.send(sender, "siege.status.not-in-city");
        }
        return city;
    }

    /** Tiempo para mostrar, redondeado hacia arriba al segundo: "7:32" o, con horas, "1:05:00". */
    public static String formatTime(Duration remaining) {
        long total = (remaining.toMillis() + 999) / 1000;
        long hours = total / 3600;
        long minutes = (total % 3600) / 60;
        long seconds = total % 60;
        return hours > 0
                ? String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds)
                : String.format(Locale.ROOT, "%d:%02d", minutes, seconds);
    }

    /** Estado para mostrar: state.active, state.at-war... (mismas claves que /cc info). */
    private Component stateName(City city) {
        if (city.pendingDeletion()) {
            return messages.get("state.deleting");
        }
        return messages.get("state." + city.state().name().toLowerCase(Locale.ROOT).replace('_', '-'));
    }

    @Override
    public List<String> suggest(CommandSender sender, String[] args) {
        List<String> options = new ArrayList<>();
        if (args.length == 1) {
            String typed = args[0].toLowerCase(Locale.ROOT);
            cities.getCities().forEach(c -> {
                if (c.key().startsWith(typed)) {
                    options.add(c.key());
                }
            });
        }
        return options;
    }
}
