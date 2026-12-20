package com.mineglicht.citycore.cities.internal.commands;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;

import org.bukkit.command.CommandSender;

import com.mineglicht.citycore.cities.api.City;
import com.mineglicht.citycore.cities.internal.CityDeletionCoordinator;
import com.mineglicht.citycore.cities.internal.CityDeletionCoordinator.Failure;
import com.mineglicht.citycore.cities.internal.CityException;
import com.mineglicht.citycore.cities.internal.CityServiceImpl;
import com.mineglicht.citycore.core.admin.AdminPermission;
import com.mineglicht.citycore.core.admin.AuditLog;
import com.mineglicht.citycore.core.command.SubCommand;
import com.mineglicht.citycore.core.message.MessageService;

/**
 * /cc delete &lt;clave&gt; [confirmar]: sin "confirmar" solo muestra un resumen;
 * con "confirmar" elimina (o reintenta una eliminación incompleta).
 */
public class DeleteCityCommand implements SubCommand {

    static final String CONFIRM = "confirmar";

    private final CityServiceImpl cities;
    private final CityDeletionCoordinator deletion;
    private final AuditLog audit;
    private final MessageService messages;

    public DeleteCityCommand(CityServiceImpl cities, CityDeletionCoordinator deletion, AuditLog audit,
                             MessageService messages) {
        this.cities = cities;
        this.deletion = deletion;
        this.audit = audit;
        this.messages = messages;
    }

    @Override
    public String getName() {
        return "delete";
    }

    @Override
    public String getPermission() {
        return AdminPermission.admin("delete");
    }

    @Override
    public String getUsage() {
        return "<clave> [confirmar]";
    }

    @Override
    public String getDescription() {
        return "Elimina una ciudad y todos sus datos";
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        if (args.length == 0) {
            CommandSupport.usage(sender, messages, this);
            return;
        }
        CommandSupport.findCity(sender, messages, cities, args[0]).ifPresent(city -> {
            if (args.length < 2 || !args[1].equalsIgnoreCase(CONFIRM)) {
                messages.send(sender, "delete.summary", "city", city.name(),
                        "citizens", cities.countCitizens(city.id()));
                messages.send(sender, "delete.confirm-hint", "key", city.key(), "confirm", CONFIRM);
            } else {
                start(sender, city);
            }
        });
    }

    private void start(CommandSender sender, City city) {
        CompletableFuture<CityDeletionCoordinator.Report> running;
        try {
            running = deletion.delete(city.id());
        } catch (CityException e) {
            CommandSupport.fail(sender, messages, e); // no existe o ya se está eliminando
            return;
        }
        audit.record(sender, "city.delete.start", "ciudad=" + city.key() + " id=" + city.id());
        messages.send(sender, "delete.started", "city", city.name());
        // El resultado llega más tarde, en el hilo principal.
        running.whenComplete((report, error) -> {
            if (error != null) {
                audit.record(sender, "city.delete.error", "ciudad=" + city.key() + " error=" + error.getMessage());
                messages.send(sender, "delete.error", "city", city.name(), "error", String.valueOf(error.getMessage()));
            } else if (report.completed()) {
                audit.record(sender, "city.delete", "ciudad=" + city.key() + " id=" + city.id());
                messages.send(sender, "delete.done", "city", report.cityName());
            } else {
                audit.record(sender, "city.delete.incomplete", "ciudad=" + city.key() + " fallos="
                        + String.join("; ", report.failures().stream().map(Failure::describe).toList()));
                messages.send(sender, "delete.incomplete", "city", report.cityName());
                for (Failure failure : report.failures()) {
                    messages.send(sender, "delete.failure." + failure.reason().name().toLowerCase(Locale.ROOT)
                            .replace('_', '-'), "module", failure.participant(), "detail", failure.detail());
                }
                messages.send(sender, "delete.retry-hint", "key", city.key(), "confirm", CONFIRM);
            }
        });
    }

    @Override
    public List<String> suggest(CommandSender sender, String[] args) {
        if (args.length == 1) {
            return CommandSupport.suggestKeys(cities, args[0]);
        }
        if (args.length == 2 && CONFIRM.startsWith(args[1].toLowerCase(Locale.ROOT))) {
            return List.of(CONFIRM);
        }
        return List.of();
    }
}
