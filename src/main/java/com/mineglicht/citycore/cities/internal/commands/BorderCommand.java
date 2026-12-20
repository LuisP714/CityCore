package com.mineglicht.citycore.cities.internal.commands;

import java.util.List;
import java.util.Optional;

import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import com.mineglicht.citycore.cities.api.City;
import com.mineglicht.citycore.cities.api.CityLocation;
import com.mineglicht.citycore.cities.internal.CityServiceImpl;
import com.mineglicht.citycore.cities.territory.api.Territory;
import com.mineglicht.citycore.cities.territory.internal.TerritoryOutline;
import com.mineglicht.citycore.cities.territory.internal.TerritoryServiceImpl;
import com.mineglicht.citycore.core.admin.AdminPermission;
import com.mineglicht.citycore.core.command.SubCommand;
import com.mineglicht.citycore.core.message.MessageService;

/** /cc border [clave]: muestra con partículas el borde de una ciudad (sin clave, la ciudad en la que estás). */
public class BorderCommand implements SubCommand {

    private final CityServiceImpl cities;
    private final TerritoryServiceImpl territories;
    private final TerritoryOutline outline;
    private final MessageService messages;

    public BorderCommand(CityServiceImpl cities, TerritoryServiceImpl territories, TerritoryOutline outline,
                         MessageService messages) {
        this.messages = messages;
        this.cities = cities;
        this.territories = territories;
        this.outline = outline;
    }

    @Override
    public String getName() {
        return "border";
    }

    @Override
    public String getPermission() {
        return AdminPermission.player("border");
    }

    @Override
    public String getUsage() {
        return "[clave]";
    }

    @Override
    public String getDescription() {
        return "Muestra con partículas el borde de una ciudad";
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        Optional<Player> maybePlayer = CommandSupport.requirePlayer(sender, messages);
        if (maybePlayer.isEmpty()) {
            return;
        }
        Player player = maybePlayer.get();
        Optional<City> city;
        if (args.length > 0) {
            city = CommandSupport.findCity(sender, messages, cities, args[0]);
        } else {
            CityLocation here = CommandSupport.toCityLocation(player.getLocation());
            city = territories.getCityAt(here.world(), (int) Math.floor(here.x()), (int) Math.floor(here.z()))
                    .flatMap(cities::getCity);
            if (city.isEmpty()) {
                messages.send(sender, "border.not-in-city");
            }
        }
        if (city.isEmpty()) {
            return;
        }
        Optional<Territory> territory = territories.getTerritory(city.get().id());
        if (territory.isEmpty()) {
            messages.send(sender, "city.no-territory", "city", city.get().name());
            return;
        }
        if (!player.getWorld().getName().equals(territory.get().world())) {
            messages.send(sender, "border.other-world", "city", city.get().name(), "world", territory.get().world());
            return;
        }
        outline.show(player, territory.get(), null);
        messages.send(sender, "border.showing", "city", city.get().name(), "territory", territory.get().describe());
    }

    @Override
    public List<String> suggest(CommandSender sender, String[] args) {
        return args.length == 1 ? CommandSupport.suggestKeys(cities, args[0]) : List.of();
    }
}
