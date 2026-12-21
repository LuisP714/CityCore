package com.mineglicht.citycore.cities.internal.commands;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import com.mineglicht.citycore.cities.api.City;
import com.mineglicht.citycore.cities.api.CityLocation;
import com.mineglicht.citycore.cities.internal.CityException;
import com.mineglicht.citycore.cities.internal.CityServiceImpl;
import com.mineglicht.citycore.cities.territory.api.Direction;
import com.mineglicht.citycore.cities.territory.internal.DirectionResolver;
import com.mineglicht.citycore.cities.territory.internal.ExpansionService;
import com.mineglicht.citycore.cities.territory.internal.TerritoryOutline;
import com.mineglicht.citycore.cities.territory.internal.TerritoryServiceImpl;
import com.mineglicht.citycore.core.admin.AdminPermission;
import com.mineglicht.citycore.core.admin.AuditLog;
import com.mineglicht.citycore.core.command.SubCommand;
import com.mineglicht.citycore.core.message.MessageService;

/**
 * /cc expand &lt;bloques&gt;: un ciudadano, dentro del territorio de su ciudad,
 * avanza el lado hacia el que mira.
 *
 * Administración: con citycore.admin.expand se puede expandir la ciudad en la
 * que estás aunque no seas ciudadano (para arreglar territorios sin ocupar una
 * plaza). Las validaciones y el cobro son los mismos y queda en la auditoría.
 */
public class ExpandCommand implements SubCommand {

    static final String ADMIN_PERMISSION = AdminPermission.admin("expand");

    private final CityServiceImpl cities;
    private final TerritoryServiceImpl territories;
    private final ExpansionService expansion;
    private final TerritoryOutline outline;
    private final AuditLog audit;
    private final MessageService messages;

    public ExpandCommand(CityServiceImpl cities, TerritoryServiceImpl territories, ExpansionService expansion,
                         TerritoryOutline outline, AuditLog audit, MessageService messages) {
        this.outline = outline;
        this.messages = messages;
        this.cities = cities;
        this.territories = territories;
        this.expansion = expansion;
        this.audit = audit;
    }

    @Override
    public String getName() {
        return "expand";
    }

    @Override
    public String getPermission() {
        return AdminPermission.player("expand");
    }

    @Override
    public String getUsage() {
        return "<bloques>";
    }

    @Override
    public String getDescription() {
        return "Amplía el territorio de tu ciudad hacia donde miras";
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        if (args.length == 0) {
            CommandSupport.usage(sender, messages, this);
            return;
        }
        int blocks;
        try {
            blocks = Integer.parseInt(args[0]);
        } catch (NumberFormatException e) {
            messages.send(sender, "expand.not-a-number");
            return;
        }
        Optional<Player> maybePlayer = CommandSupport.requirePlayer(sender, messages);
        if (maybePlayer.isEmpty()) {
            return;
        }
        Player player = maybePlayer.get();
        CityLocation position = CommandSupport.toCityLocation(player.getLocation());

        Optional<UUID> cityId = findCity(player, position);
        if (cityId.isEmpty()) {
            return;
        }
        Direction direction = DirectionResolver.fromYaw(player.getLocation().getYaw());
        try {
            ExpansionService.Result result = expansion.expand(cityId.get(), direction, blocks);
            audit.record(sender, "city.expand", "ciudad=" + result.city().key() + " direccion="
                    + direction.getDisplayName() + " bloques=" + blocks + " coste=" + result.cost()
                    + " territorio=" + result.after().describe());
            messages.send(sender, "expand.success", "city", result.city().name(), "blocks", blocks,
                    "direction", CommandSupport.direction(messages, direction), "cost", result.cost(),
                    "territory", result.after().describe());
            outline.showOnChange(player, result.after(), direction); // el lado nuevo, en amarillo
        } catch (CityException e) {
            CommandSupport.fail(sender, messages, e);
        }
    }

    /**
     * Ciudad a expandir: la del jugador, si está dentro de su territorio; si no,
     * y tiene el permiso de administración, la ciudad en la que está.
     */
    private Optional<UUID> findCity(Player player, CityLocation position) {
        Optional<City> own = cities.getCityByPlayer(player.getUniqueId());
        if (own.isPresent() && territories.contains(own.get().id(), position)) {
            return Optional.of(own.get().id());
        }
        if (player.hasPermission(ADMIN_PERMISSION)) {
            Optional<UUID> here = territories.getCityAt(position.world(),
                    (int) Math.floor(position.x()), (int) Math.floor(position.z()));
            if (here.isEmpty()) {
                messages.send(player, "expand.not-in-city");
            }
            return here;
        }
        if (own.isEmpty()) {
            messages.send(player, "expand.no-city");
        } else {
            messages.send(player, "expand.outside-own", "city", own.get().name());
        }
        return Optional.empty();
    }

    @Override
    public List<String> suggest(CommandSender sender, String[] args) {
        return List.of();
    }
}
