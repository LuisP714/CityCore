package com.mineglicht.citycore.economy.internal.commands;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.logging.Logger;

import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import com.mineglicht.citycore.cities.api.City;
import com.mineglicht.citycore.cities.api.CityService;
import com.mineglicht.citycore.core.admin.AdminPermission;
import com.mineglicht.citycore.core.command.SubCommand;
import com.mineglicht.citycore.core.message.MessageService;
import com.mineglicht.citycore.economy.internal.CoinLedger;

/**
 * /cc fund: fondo colectivo de tu ciudad.
 * /cc fund deposit &lt;cantidad&gt;: donar GLICHTCOINS tuyos al fondo de tu ciudad
 * (solo ciudadanos, a su propia ciudad).
 */
public class FundCommand implements SubCommand {

    private final CoinLedger ledger;
    private final Supplier<Optional<CityService>> cities;
    private final MessageService messages;
    private final Logger logger;

    /** @param cities CityService, pedido en cada uso (la economía no depende del módulo de ciudades) */
    public FundCommand(CoinLedger ledger, Supplier<Optional<CityService>> cities, MessageService messages,
                       Logger logger) {
        this.ledger = ledger;
        this.cities = cities;
        this.messages = messages;
        this.logger = logger;
    }

    @Override
    public String getName() {
        return "fund";
    }

    @Override
    public String getPermission() {
        return AdminPermission.player("fund");
    }

    @Override
    public String getUsage() {
        return "[deposit <cantidad>]";
    }

    @Override
    public String getDescription() {
        return "Fondo de tu ciudad y donaciones";
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            messages.send(sender, "command.player-only");
            return;
        }
        Optional<City> found = cities.get().flatMap(service -> service.getCityByPlayer(player.getUniqueId()));
        if (found.isEmpty()) {
            messages.send(sender, "fund.no-city");
            return;
        }
        City city = found.get();
        if (args.length == 0) {
            messages.send(sender, "fund.balance", "city", city.name(), "fund", ledger.fund(city.id()));
            return;
        }
        if (!args[0].equalsIgnoreCase("deposit") || args.length < 2) {
            messages.send(sender, "command.usage", "command", getName(), "usage", getUsage());
            return;
        }
        if (city.pendingDeletion()) {
            messages.send(sender, "city.being-deleted", "city", city.name());
            return;
        }
        Optional<Long> amount = EconomyCommands.parseAmount(args[1]);
        if (amount.isEmpty()) {
            messages.send(sender, "money.invalid-amount");
            return;
        }
        if (!ledger.hasAccount(player.getUniqueId()) || !ledger.donate(player.getUniqueId(), city.id(), amount.get())) {
            messages.send(sender, "fund.not-enough", "balance", ledger.balance(player.getUniqueId()));
            return;
        }
        logger.info("Economía: " + player.getName() + " donó " + amount.get() + " al fondo de " + city.name() + ".");
        messages.send(sender, "fund.deposited", "city", city.name(), "amount", amount.get(),
                "fund", ledger.fund(city.id()), "balance", ledger.balance(player.getUniqueId()));
    }

    @Override
    public List<String> suggest(CommandSender sender, String[] args) {
        return args.length == 1 && "deposit".startsWith(args[0].toLowerCase(Locale.ROOT))
                ? List.of("deposit") : List.of();
    }
}
