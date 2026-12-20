package com.mineglicht.citycore.cities.internal.commands;

import java.util.Collection;

import org.bukkit.command.CommandSender;

import com.mineglicht.citycore.cities.api.City;
import com.mineglicht.citycore.cities.internal.CityDeletionCoordinator;
import com.mineglicht.citycore.cities.internal.CityServiceImpl;
import com.mineglicht.citycore.core.admin.AdminPermission;
import com.mineglicht.citycore.core.command.SubCommand;
import com.mineglicht.citycore.core.message.MessageService;

/** /cc list: todas las ciudades con su clave, estado y habitantes. */
public class CityListCommand implements SubCommand {

    private final CityServiceImpl cities;
    private final CityDeletionCoordinator deletion;
    private final MessageService messages;

    public CityListCommand(CityServiceImpl cities, CityDeletionCoordinator deletion, MessageService messages) {
        this.cities = cities;
        this.deletion = deletion;
        this.messages = messages;
    }

    @Override
    public String getName() {
        return "list";
    }

    @Override
    public String getPermission() {
        return AdminPermission.player("list");
    }

    @Override
    public String getDescription() {
        return "Lista de ciudades";
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        Collection<City> all = cities.getCities();
        messages.send(sender, "list.header", "count", all.size());
        if (all.isEmpty()) {
            messages.send(sender, "list.empty");
            return;
        }
        for (City city : all) {
            messages.send(sender, "list.entry", "city", city.name(), "key", city.key(),
                    "state", CommandSupport.status(messages, city, deletion),
                    "citizens", cities.countCitizens(city.id()), "capacity", cities.getCapacity());
        }
    }
}
