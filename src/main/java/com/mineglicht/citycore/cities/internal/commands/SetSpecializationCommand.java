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

/** /cc setspecialization &lt;clave&gt; [texto]: pone la especialización (sin texto, la quita). */
public class SetSpecializationCommand implements SubCommand {

    private final CityServiceImpl cities;
    private final AuditLog audit;
    private final MessageService messages;

    public SetSpecializationCommand(CityServiceImpl cities, AuditLog audit, MessageService messages) {
        this.cities = cities;
        this.audit = audit;
        this.messages = messages;
    }

    @Override
    public String getName() {
        return "setspecialization";
    }

    @Override
    public String getPermission() {
        return AdminPermission.admin("setspecialization");
    }

    @Override
    public String getUsage() {
        return "<clave> [texto]";
    }

    @Override
    public String getDescription() {
        return "Pone o quita la especialización de una ciudad";
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        if (args.length == 0) {
            CommandSupport.usage(sender, messages, this);
            return;
        }
        CommandSupport.findCity(sender, messages, cities, args[0]).ifPresent(city -> {
            try {
                City updated = cities.setSpecialization(city.id(), CommandSupport.joinFrom(args, 1));
                audit.record(sender, "city.setspecialization", "ciudad=" + city.key() + " valor="
                        + updated.getSpecialization().orElse("(ninguna)"));
                if (updated.getSpecialization().isPresent()) {
                    messages.send(sender, "setspecialization.success", "city", city.name(),
                            "specialization", updated.getSpecialization().get());
                } else {
                    messages.send(sender, "setspecialization.removed", "city", city.name());
                }
            } catch (CityException e) {
                CommandSupport.fail(sender, messages, e);
            }
        });
    }

    @Override
    public List<String> suggest(CommandSender sender, String[] args) {
        return args.length == 1 ? CommandSupport.suggestKeys(cities, args[0]) : List.of();
    }
}
