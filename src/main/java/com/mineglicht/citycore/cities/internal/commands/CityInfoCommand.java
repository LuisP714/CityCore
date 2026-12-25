package com.mineglicht.citycore.cities.internal.commands;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;

import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import com.mineglicht.citycore.cities.api.City;
import com.mineglicht.citycore.cities.internal.CityDeletionCoordinator;
import com.mineglicht.citycore.cities.internal.CityServiceImpl;
import com.mineglicht.citycore.cities.territory.api.TerritoryService;
import com.mineglicht.citycore.core.admin.AdminPermission;
import com.mineglicht.citycore.core.command.SubCommand;
import com.mineglicht.citycore.core.message.MessageService;
import com.mineglicht.citycore.economy.api.EconomyService;
import com.mineglicht.citycore.progression.api.CityLevelService;

/** /cc info [clave]: información pública de una ciudad (sin clave, la tuya). */
public class CityInfoCommand implements SubCommand {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd")
            .withZone(ZoneId.systemDefault());

    private final CityServiceImpl cities;
    private final TerritoryService territories;
    private final CityDeletionCoordinator deletion;
    private final CityLevelService levels;
    private final EconomyService economy;
    private final MessageService messages;

    public CityInfoCommand(CityServiceImpl cities, TerritoryService territories, CityDeletionCoordinator deletion,
                           CityLevelService levels, EconomyService economy, MessageService messages) {
        this.cities = cities;
        this.territories = territories;
        this.deletion = deletion;
        this.levels = levels;
        this.economy = economy;
        this.messages = messages;
    }

    @Override
    public String getName() {
        return "info";
    }

    @Override
    public String getPermission() {
        return AdminPermission.player("info");
    }

    @Override
    public String getUsage() {
        return "[clave]";
    }

    @Override
    public String getDescription() {
        return "Información de una ciudad";
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        Optional<City> city;
        if (args.length > 0) {
            city = CommandSupport.findCity(sender, messages, cities, args[0]);
        } else if (sender instanceof Player player) {
            city = cities.getCityByPlayer(player.getUniqueId());
            if (city.isEmpty()) {
                messages.send(sender, "info.no-city");
            }
        } else {
            CommandSupport.usage(sender, messages, this);
            city = Optional.empty();
        }
        city.ifPresent(c -> show(sender, c));
    }

    private void show(CommandSender sender, City city) {
        messages.send(sender, "info.header", "city", city.name(), "key", city.key());
        messages.send(sender, "info.state", "state", CommandSupport.status(messages, city, deletion));
        messages.send(sender, "info.level", "level", levels.getLevel(city.id()));
        messages.send(sender, "info.fund", "fund", economy.getBalance(city.id()));
        messages.send(sender, "info.citizens", "citizens", cities.countCitizens(city.id()),
                "capacity", cities.getCapacity());
        messages.send(sender, "info.spawn", "spawn", city.spawn().describe());
        territories.getTerritory(city.id()).ifPresentOrElse(
                t -> messages.send(sender, "info.territory", "world", t.world(), "territory", t.describe()),
                () -> messages.send(sender, "info.no-territory"));
        city.getSpecialization().ifPresentOrElse(
                s -> messages.send(sender, "info.specialization", "specialization", s),
                () -> messages.send(sender, "info.no-specialization"));
        messages.send(sender, "info.founded", "date", DATE.format(city.createdAt()));
    }

    @Override
    public List<String> suggest(CommandSender sender, String[] args) {
        return args.length == 1 ? CommandSupport.suggestKeys(cities, args[0]) : List.of();
    }
}
