package com.mineglicht.citycore.cities.internal.commands;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.bukkit.Location;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import com.mineglicht.citycore.cities.api.City;
import com.mineglicht.citycore.cities.api.CityLocation;
import com.mineglicht.citycore.cities.api.CityState;
import com.mineglicht.citycore.cities.internal.CityDeletionCoordinator;
import com.mineglicht.citycore.cities.internal.CityException;
import com.mineglicht.citycore.cities.internal.CityServiceImpl;
import com.mineglicht.citycore.cities.territory.api.Direction;
import com.mineglicht.citycore.core.command.SubCommand;
import com.mineglicht.citycore.core.message.MessageService;

import net.kyori.adventure.text.Component;

/**
 * Utilidades comunes de los comandos de ciudades: mensajes (messages.yml),
 * buscar ciudad, posiciones.
 */
final class CommandSupport {

    private CommandSupport() {
    }

    /** Muestra el error de una CityException con su mensaje de messages.yml. */
    static void fail(CommandSender sender, MessageService messages, CityException e) {
        messages.send(sender, e.getKey(), localize(messages, e.getPlaceholders()));
    }

    /** "Uso: /cc <comando> <argumentos>" (command.usage). */
    static void usage(CommandSender sender, MessageService messages, SubCommand command) {
        messages.send(sender, "command.usage", "command", command.getName(), "usage", command.getUsage());
    }

    /**
     * Traduce los valores que son estados o direcciones (los servicios los pasan
     * como enum para no escribir texto): CityState → state.*, Direction → direction.*.
     */
    static Object[] localize(MessageService messages, Object[] placeholders) {
        Object[] result = placeholders.clone();
        for (int i = 1; i < result.length; i += 2) {
            if (result[i] instanceof CityState state) {
                result[i] = state(messages, state);
            } else if (result[i] instanceof Direction direction) {
                result[i] = direction(messages, direction);
            }
        }
        return result;
    }

    /** Nombre del estado: state.active, state.at-war... */
    static Component state(MessageService messages, CityState state) {
        return messages.get("state." + keyOf(state));
    }

    /** Nombre de la dirección: direction.north... */
    static Component direction(MessageService messages, Direction direction) {
        return messages.get("direction." + keyOf(direction));
    }

    /** Estado para mostrar, teniendo en cuenta la eliminación. */
    static Component status(MessageService messages, City city, CityDeletionCoordinator deletion) {
        if (deletion.isRunning(city.id())) {
            return messages.get("state.deleting");
        }
        if (city.pendingDeletion()) {
            return messages.get("state.deletion-incomplete");
        }
        return state(messages, city.state());
    }

    /** AT_WAR → "at-war". */
    private static String keyOf(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT).replace('_', '-');
    }

    /** Busca la ciudad por clave; si no existe, avisa y devuelve vacío. */
    static Optional<City> findCity(CommandSender sender, MessageService messages, CityServiceImpl cities,
                                   String key) {
        Optional<City> city = cities.getCityByKey(key);
        if (city.isEmpty()) {
            messages.send(sender, "city.unknown-key", "key", key);
        }
        return city;
    }

    /** El jugador que ejecuta, o vacío (con aviso) si es la consola. */
    static Optional<Player> requirePlayer(CommandSender sender, MessageService messages) {
        if (sender instanceof Player player) {
            return Optional.of(player);
        }
        messages.send(sender, "command.player-only");
        return Optional.empty();
    }

    static CityLocation toCityLocation(Location location) {
        return new CityLocation(location.getWorld().getName(), location.getX(), location.getY(), location.getZ(),
                location.getYaw(), location.getPitch());
    }

    /** Une los argumentos desde una posición ("La", "Rinconada" → "La Rinconada"). */
    static String joinFrom(String[] args, int from) {
        return String.join(" ", Arrays.copyOfRange(args, Math.min(from, args.length), args.length));
    }

    /** Claves de ciudad que empiezan por lo escrito, para el autocompletado. */
    static List<String> suggestKeys(CityServiceImpl cities, String typed) {
        String prefix = typed.toLowerCase(Locale.ROOT);
        return cities.getCities().stream().map(City::key).filter(k -> k.startsWith(prefix)).toList();
    }
}
