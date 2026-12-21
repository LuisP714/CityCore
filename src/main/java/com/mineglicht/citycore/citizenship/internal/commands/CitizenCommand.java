package com.mineglicht.citycore.citizenship.internal.commands;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.bukkit.OfflinePlayer;
import org.bukkit.Server;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import com.mineglicht.citycore.cities.api.City;
import com.mineglicht.citycore.cities.api.CityService;
import com.mineglicht.citycore.citizenship.internal.CitizenshipServiceImpl;
import com.mineglicht.citycore.citizenship.internal.CitySelectionGui;
import com.mineglicht.citycore.citizenship.internal.JoinResult;
import com.mineglicht.citycore.core.admin.AdminPermission;
import com.mineglicht.citycore.core.admin.AuditLog;
import com.mineglicht.citycore.core.command.SubCommand;
import com.mineglicht.citycore.core.message.MessageService;

/**
 * Administración de la ciudadanía (paso 4.4), con citycore.admin.citizen:
 *   /cc citizen &lt;jugador&gt;                   ciudad del jugador (o sin ciudad / fase inicial)
 *   /cc citizen set &lt;jugador&gt; &lt;ciudad&gt;      asignar o reasignar (comprueba capacidad y estado)
 *   /cc citizen remove &lt;jugador&gt;            quitar la ciudad (se queda donde está, sin ciudad)
 *
 * Funciona con jugadores desconectados (la ciudadanía está entera en memoria). Si está
 * conectado, se le avisa y, al asignarle ciudad, se le lleva a su spawn. Un desconectado
 * no se teletransporta al volver. Todo queda en el registro de auditoría.
 */
public class CitizenCommand implements SubCommand {

    static final String PERMISSION = AdminPermission.admin("citizen");
    private static final List<String> OPERATIONS = List.of("set", "remove");

    private final CitizenshipServiceImpl citizenship;
    private final CityService cities;
    private final CitySelectionGui gui;
    private final Server server;
    private final AuditLog audit;
    private final MessageService messages;

    public CitizenCommand(CitizenshipServiceImpl citizenship, CityService cities, CitySelectionGui gui,
                          Server server, AuditLog audit, MessageService messages) {
        this.citizenship = citizenship;
        this.cities = cities;
        this.gui = gui;
        this.server = server;
        this.audit = audit;
        this.messages = messages;
    }

    @Override
    public String getName() {
        return "citizen";
    }

    @Override
    public String getPermission() {
        return PERMISSION;
    }

    @Override
    public String getUsage() {
        return "<jugador> | set <jugador> <ciudad> | remove <jugador>";
    }

    @Override
    public String getDescription() {
        return "Consulta, asigna o quita la ciudad de un jugador";
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        if (args.length == 0) {
            usage(sender);
            return;
        }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "set" -> {
                if (args.length < 3) {
                    usage(sender);
                } else {
                    set(sender, args[1], args[2]);
                }
            }
            case "remove" -> {
                if (args.length < 2) {
                    usage(sender);
                } else {
                    remove(sender, args[1]);
                }
            }
            default -> info(sender, args[0]);
        }
    }

    // ---------- Operaciones ----------

    private void info(CommandSender sender, String playerName) {
        Optional<OfflinePlayer> found = findPlayer(sender, playerName);
        if (found.isEmpty()) {
            return;
        }
        UUID id = found.get().getUniqueId();
        String name = nameOf(found.get(), playerName);
        Optional<UUID> cityId = citizenship.getCityOf(id);
        if (cityId.isPresent()) {
            messages.send(sender, "citizen.info", "player", name, "city", cityName(cityId.get()));
        } else if (citizenship.hasHadCity(id)) {
            messages.send(sender, "citizen.info-no-city", "player", name);
        } else {
            messages.send(sender, "citizen.info-initial", "player", name);
        }
    }

    private void set(CommandSender sender, String playerName, String cityKey) {
        Optional<OfflinePlayer> found = findPlayer(sender, playerName);
        if (found.isEmpty()) {
            return;
        }
        Optional<City> city = cities.getCityByKey(cityKey);
        if (city.isEmpty()) {
            messages.send(sender, "citizen.unknown-city", "key", cityKey);
            return;
        }
        UUID id = found.get().getUniqueId();
        String name = nameOf(found.get(), playerName);
        String cityName = city.get().name();
        Optional<UUID> previous = citizenship.getCityOf(id);
        JoinResult result = citizenship.reassign(id, city.get().id(), "admin (" + sender.getName() + ")");
        switch (result) {
            case OK -> {
                messages.send(sender, "citizen.set", "player", name, "city", cityName);
                Player target = server.getPlayer(id);
                if (target != null) {
                    messages.send(target, "citizen.assigned", "city", cityName);
                    gui.teleportToSpawn(target, city.get().id(), cityName);
                } else {
                    messages.send(sender, "citizen.offline", "player", name);
                }
                audit.record(sender, "citizen.set", "jugador=" + name + " ciudad=" + city.get().key()
                        + " anterior=" + previous.map(this::cityKey).orElse("ninguna"));
            }
            case ALREADY_CITIZEN -> messages.send(sender, "citizen.already", "player", name, "city", cityName);
            case CITY_FULL -> messages.send(sender, "citizen.full", "city", cityName,
                    "capacity", cities.getCapacity());
            case CITY_NOT_ACCEPTING -> messages.send(sender, "citizen.not-accepting", "city", cityName);
            case CITY_NOT_FOUND -> messages.send(sender, "citizen.unknown-city", "key", cityKey);
        }
    }

    private void remove(CommandSender sender, String playerName) {
        Optional<OfflinePlayer> found = findPlayer(sender, playerName);
        if (found.isEmpty()) {
            return;
        }
        UUID id = found.get().getUniqueId();
        String name = nameOf(found.get(), playerName);
        Optional<UUID> removed = citizenship.remove(id, "admin (" + sender.getName() + ")");
        if (removed.isEmpty()) {
            messages.send(sender, "citizen.no-city", "player", name);
            return;
        }
        String cityName = cityName(removed.get());
        messages.send(sender, "citizen.removed", "player", name, "city", cityName);
        Player target = server.getPlayer(id);
        if (target != null) {
            messages.send(target, "citizen.removed-you", "city", cityName);
        }
        audit.record(sender, "citizen.remove", "jugador=" + name + " ciudad=" + cityKey(removed.get()));
    }

    // ---------- Ayudas ----------

    private void usage(CommandSender sender) {
        messages.send(sender, "command.usage", "command", getName(), "usage", getUsage());
    }

    /**
     * Busca al jugador por nombre: conectado, o que haya entrado alguna vez (sin consultas
     * a internet, que podrían bloquear el servidor). Si no existe, avisa y devuelve vacío.
     */
    private Optional<OfflinePlayer> findPlayer(CommandSender sender, String name) {
        Player online = server.getPlayerExact(name);
        if (online != null) {
            return Optional.of(online);
        }
        OfflinePlayer cached = server.getOfflinePlayerIfCached(name);
        if (cached != null && cached.hasPlayedBefore()) {
            return Optional.of(cached);
        }
        messages.send(sender, "citizen.unknown-player", "player", name);
        return Optional.empty();
    }

    private static String nameOf(OfflinePlayer player, String typed) {
        return player.getName() == null ? typed : player.getName();
    }

    /** Nombre de la ciudad; si ya no existe, su id (para no ocultar el dato). */
    private String cityName(UUID cityId) {
        return cities.getCity(cityId).map(City::name).orElse(cityId.toString());
    }

    private String cityKey(UUID cityId) {
        return cities.getCity(cityId).map(City::key).orElse(cityId.toString());
    }

    @Override
    public List<String> suggest(CommandSender sender, String[] args) {
        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        List<String> options = new ArrayList<>();
        String operation = args[0].toLowerCase(Locale.ROOT);
        if (args.length == 1) {
            options.addAll(OPERATIONS);
            server.getOnlinePlayers().forEach(p -> options.add(p.getName()));
        } else if (args.length == 2 && OPERATIONS.contains(operation)) {
            server.getOnlinePlayers().forEach(p -> options.add(p.getName()));
        } else if (args.length == 3 && operation.equals("set")) {
            cities.getCities().forEach(c -> options.add(c.key()));
        }
        return options.stream().filter(o -> o.toLowerCase(Locale.ROOT).startsWith(typed)).toList();
    }
}
