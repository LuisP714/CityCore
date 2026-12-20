package com.mineglicht.citycore.cities.internal.commands;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.bukkit.command.CommandSender;

import com.mineglicht.citycore.cities.api.CityState;
import com.mineglicht.citycore.cities.api.StateChange;
import com.mineglicht.citycore.cities.internal.CityServiceImpl;
import com.mineglicht.citycore.cities.internal.CityStateMachine;
import com.mineglicht.citycore.core.admin.AdminPermission;
import com.mineglicht.citycore.core.admin.AuditLog;
import com.mineglicht.citycore.core.command.SubCommand;
import com.mineglicht.citycore.core.message.MessageService;

/**
 * /cc setstate &lt;clave&gt; [estado]: estados administrativos. Sin estado, Activa.
 * Solo se puede poner activa, inactiva o bloqueada (ver CityStateMachine).
 */
public class SetStateCommand implements SubCommand {

    /** Estados que un administrador puede escribir. */
    private static final List<CityState> ADMIN_TARGETS = List.of(CityState.ACTIVE, CityState.INACTIVE,
            CityState.BLOCKED);

    private final CityServiceImpl cities;
    private final AuditLog audit;
    private final MessageService messages;

    public SetStateCommand(CityServiceImpl cities, AuditLog audit, MessageService messages) {
        this.cities = cities;
        this.audit = audit;
        this.messages = messages;
    }

    @Override
    public String getName() {
        return "setstate";
    }

    @Override
    public String getPermission() {
        return AdminPermission.admin("setstate");
    }

    @Override
    public String getUsage() {
        return "<clave> [activa|inactiva|bloqueada]";
    }

    @Override
    public String getDescription() {
        return "Cambia el estado de una ciudad";
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        if (args.length == 0) {
            CommandSupport.usage(sender, messages, this);
            return;
        }
        Optional<CityState> target = args.length < 2 ? Optional.of(CityState.ACTIVE)
                : CityState.fromCommandName(args[1]).filter(ADMIN_TARGETS::contains);
        if (target.isEmpty()) {
            messages.send(sender, "setstate.invalid-state");
            return;
        }
        CityState state = target.get();
        CommandSupport.findCity(sender, messages, cities, args[0]).ifPresent(city -> {
            CityState old = city.state();
            Object[] values = {"city", city.name(), "from", CommandSupport.state(messages, old),
                    "to", CommandSupport.state(messages, state)};
            switch (cities.setState(city.id(), state, StateChange.Cause.ADMIN)) {
                case CHANGED -> {
                    audit.record(sender, "city.setstate", "ciudad=" + city.key() + " de=" + old.getCommandName()
                            + " a=" + state.getCommandName());
                    messages.send(sender, "setstate.changed", values);
                }
                case NO_CHANGE -> messages.send(sender, "setstate.no-change", values);
                case INVALID_TRANSITION -> messages.send(sender, CityStateMachine.isAdministrative(state)
                        ? "setstate.invalid-transition" : "setstate.invalid-transition-war", values);
                case BEING_DELETED -> messages.send(sender, "city.being-deleted", values);
                case CITY_NOT_FOUND -> messages.send(sender, "city.not-found");
            }
        });
    }

    @Override
    public List<String> suggest(CommandSender sender, String[] args) {
        if (args.length == 1) {
            return CommandSupport.suggestKeys(cities, args[0]);
        }
        if (args.length == 2) {
            String prefix = args[1].toLowerCase(Locale.ROOT);
            return ADMIN_TARGETS.stream().map(CityState::getCommandName).filter(n -> n.startsWith(prefix)).toList();
        }
        return List.of();
    }
}
