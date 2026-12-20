package com.mineglicht.citycore.cities.internal.commands;

import java.util.List;

import org.bukkit.command.CommandSender;

import com.mineglicht.citycore.cities.api.City;
import com.mineglicht.citycore.cities.internal.CityException;
import com.mineglicht.citycore.cities.internal.CityServiceImpl;
import com.mineglicht.citycore.core.admin.AdminPermission;
import com.mineglicht.citycore.core.admin.AuditLog;
import com.mineglicht.citycore.core.command.SubCommand;
import com.mineglicht.citycore.core.message.MessageService;

/** /cc setspawn &lt;clave&gt;: pone el spawn de la ciudad en tu posición (dentro de su territorio). */
public class SetSpawnCommand implements SubCommand {

    private final CityServiceImpl cities;
    private final AuditLog audit;
    private final MessageService messages;

    public SetSpawnCommand(CityServiceImpl cities, AuditLog audit, MessageService messages) {
        this.cities = cities;
        this.audit = audit;
        this.messages = messages;
    }

    @Override
    public String getName() {
        return "setspawn";
    }

    @Override
    public String getPermission() {
        return AdminPermission.admin("setspawn");
    }

    @Override
    public String getUsage() {
        return "<clave>";
    }

    @Override
    public String getDescription() {
        return "Pone el spawn de una ciudad en tu posición";
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        if (args.length == 0) {
            CommandSupport.usage(sender, messages, this);
            return;
        }
        CommandSupport.requirePlayer(sender, messages).ifPresent(player ->
                CommandSupport.findCity(sender, messages, cities, args[0]).ifPresent(city -> {
                    try {
                        City updated = cities.setSpawn(city.id(), CommandSupport.toCityLocation(player.getLocation()));
                        audit.record(sender, "city.setspawn", "ciudad=" + city.key() + " spawn="
                                + updated.spawn().describe());
                        messages.send(sender, "setspawn.success", "city", city.name(),
                                "spawn", updated.spawn().describe());
                    } catch (CityException e) {
                        CommandSupport.fail(sender, messages, e);
                    }
                }));
    }

    @Override
    public List<String> suggest(CommandSender sender, String[] args) {
        return args.length == 1 ? CommandSupport.suggestKeys(cities, args[0]) : List.of();
    }
}
