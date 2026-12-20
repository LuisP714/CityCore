package com.mineglicht.citycore.cities.internal.commands;

import org.bukkit.command.CommandSender;

import com.mineglicht.citycore.cities.api.City;
import com.mineglicht.citycore.cities.internal.CityException;
import com.mineglicht.citycore.cities.internal.CityServiceImpl;
import com.mineglicht.citycore.cities.territory.internal.TerritoryOutline;
import com.mineglicht.citycore.cities.territory.internal.TerritoryServiceImpl;
import com.mineglicht.citycore.core.admin.AdminPermission;
import com.mineglicht.citycore.core.admin.AuditLog;
import com.mineglicht.citycore.core.command.SubCommand;
import com.mineglicht.citycore.core.message.MessageService;

/** /cc create &lt;nombre&gt;: crea una ciudad con tu posición como spawn y centro, y muestra su borde. */
public class CreateCityCommand implements SubCommand {

    private final CityServiceImpl cities;
    private final TerritoryServiceImpl territories;
    private final TerritoryOutline outline;
    private final AuditLog audit;
    private final MessageService messages;

    public CreateCityCommand(CityServiceImpl cities, TerritoryServiceImpl territories, TerritoryOutline outline,
                             AuditLog audit, MessageService messages) {
        this.cities = cities;
        this.territories = territories;
        this.outline = outline;
        this.audit = audit;
        this.messages = messages;
    }

    @Override
    public String getName() {
        return "create";
    }

    @Override
    public String getPermission() {
        return AdminPermission.admin("create");
    }

    @Override
    public String getUsage() {
        return "<nombre>";
    }

    @Override
    public String getDescription() {
        return "Crea una ciudad en tu posición";
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        if (args.length == 0) {
            CommandSupport.usage(sender, messages, this);
            return;
        }
        CommandSupport.requirePlayer(sender, messages).ifPresent(player -> {
            try {
                City city = cities.createCity(CommandSupport.joinFrom(args, 0),
                        CommandSupport.toCityLocation(player.getLocation()));
                audit.record(sender, "city.create", "ciudad=" + city.key() + " id=" + city.id());
                messages.send(sender, "create.success", "city", city.name(), "key", city.key(),
                        "spawn", city.spawn().describe());
                territories.getTerritory(city.id()).ifPresent(t -> outline.showOnChange(player, t, null));
            } catch (CityException e) {
                CommandSupport.fail(sender, messages, e);
            }
        });
    }
}
