package com.mineglicht.citycore.economy.internal.commands;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Stream;

import org.bukkit.OfflinePlayer;
import org.bukkit.Server;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import com.mineglicht.citycore.cities.api.City;
import com.mineglicht.citycore.cities.api.CityService;
import com.mineglicht.citycore.core.admin.AuditLog;
import com.mineglicht.citycore.core.command.SubCommand;
import com.mineglicht.citycore.core.message.MessageService;
import com.mineglicht.citycore.economy.internal.CoinLedger;

/**
 * /cc treasury (citycore.admin.treasury):
 *   /cc treasury                                           tesoro, saldos, fondos, total emitido y comprobación
 *   /cc treasury give &lt;jugador&gt; &lt;cantidad&gt; [motivo]        premio: del tesoro al jugador
 *   /cc treasury take &lt;jugador&gt; &lt;cantidad&gt; [motivo]        sanción: del jugador al tesoro (sin bajar de 0)
 *   /cc treasury give-city &lt;ciudad&gt; &lt;cantidad&gt; [motivo]   del tesoro al fondo de la ciudad
 *   /cc treasury take-city &lt;ciudad&gt; &lt;cantidad&gt; [motivo]   del fondo de la ciudad al tesoro (sin bajar de 0)
 *
 * No hay "set": crearía o borraría dinero. Todo queda en la auditoría.
 */
public class TreasuryCommand implements SubCommand {

    private static final List<String> PLAYER_OPERATIONS = List.of("give", "take");
    private static final List<String> CITY_OPERATIONS = List.of("give-city", "take-city");

    private final CoinLedger ledger;
    private final Server server;
    private final Supplier<Optional<CityService>> cities;
    private final AuditLog audit;
    private final MessageService messages;

    /** @param cities CityService, pedido en cada uso (la economía no depende del módulo de ciudades) */
    public TreasuryCommand(CoinLedger ledger, Server server, Supplier<Optional<CityService>> cities, AuditLog audit,
                           MessageService messages) {
        this.ledger = ledger;
        this.server = server;
        this.cities = cities;
        this.audit = audit;
        this.messages = messages;
    }

    @Override
    public String getName() {
        return "treasury";
    }

    @Override
    public String getPermission() {
        return EconomyCommands.ADMIN_PERMISSION;
    }

    @Override
    public String getUsage() {
        return "[give|take <jugador> | give-city|take-city <ciudad>] <cantidad> [motivo]";
    }

    @Override
    public String getDescription() {
        return "Tesoro del Estado: estado, premios y sanciones";
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        if (args.length == 0) {
            showStatus(sender);
            return;
        }
        String operation = args[0].toLowerCase(Locale.ROOT);
        boolean forCity = CITY_OPERATIONS.contains(operation);
        if ((!forCity && !PLAYER_OPERATIONS.contains(operation)) || args.length < 3) {
            messages.send(sender, "command.usage", "command", getName(), "usage", getUsage());
            return;
        }
        Optional<Long> amount = EconomyCommands.parseAmount(args[2]);
        if (amount.isEmpty()) {
            messages.send(sender, "money.invalid-amount");
            return;
        }
        String reason = args.length > 3 ? String.join(" ", Arrays.copyOfRange(args, 3, args.length)) : "-";
        if (forCity) {
            moveCity(sender, operation.equals("give-city"), args[1], amount.get(), reason);
        } else {
            movePlayer(sender, operation.equals("give"), args[1], amount.get(), reason);
        }
    }

    private void movePlayer(CommandSender sender, boolean give, String typed, long amount, String reason) {
        Optional<OfflinePlayer> found = EconomyCommands.findPlayer(server, typed);
        if (found.isEmpty()) {
            messages.send(sender, "money.unknown-player", "player", typed);
            return;
        }
        UUID id = found.get().getUniqueId();
        String name = EconomyCommands.nameOf(found.get(), typed);
        if (!ledger.hasAccount(id)) {
            messages.send(sender, "money.no-account", "player", name);
            return;
        }
        long value = amount;
        if (give) {
            if (!ledger.payFromTreasury(id, value)) {
                messages.send(sender, "treasury.not-enough", "treasury", ledger.treasury());
                return;
            }
            messages.send(sender, "treasury.given", "player", name, "amount", value, "balance", ledger.balance(id));
        } else {
            value = Math.min(value, ledger.balance(id));
            ledger.payToTreasury(id, value); // siempre alcanza: no se quita más de lo que tiene
            messages.send(sender, "treasury.taken", "player", name, "amount", value, "balance", ledger.balance(id));
        }
        audit.record(sender, "treasury." + (give ? "give" : "take"), "jugador=" + name + " cantidad=" + value
                + " saldo=" + ledger.balance(id) + " tesoro=" + ledger.treasury() + " motivo=" + reason);
    }

    private void moveCity(CommandSender sender, boolean give, String key, long amount, String reason) {
        Optional<City> found = EconomyCommands.findCity(cities, key);
        if (found.isEmpty()) {
            messages.send(sender, "city.unknown-key", "key", key);
            return;
        }
        City city = found.get();
        if (city.pendingDeletion()) {
            messages.send(sender, "city.being-deleted", "city", city.name());
            return;
        }
        long value = amount;
        if (give) {
            if (!ledger.treasuryToFund(city.id(), value)) {
                messages.send(sender, "treasury.not-enough", "treasury", ledger.treasury());
                return;
            }
            messages.send(sender, "treasury.given-city", "city", city.name(), "amount", value,
                    "fund", ledger.fund(city.id()));
        } else {
            value = Math.min(value, ledger.fund(city.id()));
            ledger.fundToTreasury(city.id(), value); // siempre alcanza: no se quita más de lo que tiene
            messages.send(sender, "treasury.taken-city", "city", city.name(), "amount", value,
                    "fund", ledger.fund(city.id()));
        }
        audit.record(sender, "treasury." + (give ? "give-city" : "take-city"), "ciudad=" + city.name()
                + " cantidad=" + value + " fondo=" + ledger.fund(city.id()) + " tesoro=" + ledger.treasury()
                + " motivo=" + reason);
    }

    private void showStatus(CommandSender sender) {
        CoinLedger.Audit result = ledger.audit();
        messages.send(sender, "treasury.status", "treasury", result.treasury(), "balances", result.balances(),
                "funds", result.funds(), "total", result.totalIssued());
        if (result.balanced()) {
            messages.send(sender, "treasury.balanced");
        } else {
            messages.send(sender, "treasury.unbalanced", "difference", result.difference());
        }
    }

    @Override
    public List<String> suggest(CommandSender sender, String[] args) {
        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        Stream<String> options;
        String operation = args[0].toLowerCase(Locale.ROOT);
        if (args.length == 1) {
            options = Stream.concat(PLAYER_OPERATIONS.stream(), CITY_OPERATIONS.stream());
        } else if (args.length == 2 && PLAYER_OPERATIONS.contains(operation)) {
            options = server.getOnlinePlayers().stream().map(Player::getName);
        } else if (args.length == 2 && CITY_OPERATIONS.contains(operation)) {
            options = cities.get().stream().flatMap(service -> service.getCities().stream()).map(City::key);
        } else {
            return List.of();
        }
        return options.filter(o -> o.toLowerCase(Locale.ROOT).startsWith(typed)).toList();
    }
}
