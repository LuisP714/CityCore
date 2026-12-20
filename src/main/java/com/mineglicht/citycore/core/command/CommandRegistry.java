package com.mineglicht.citycore.core.command;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.Predicate;

/**
 * Lista de subcomandos de /cc. Los módulos registran aquí los suyos y
 * {@link CcCommand} la consulta en cada uso, así que el orden de registro da igual.
 *
 * Los permisos se reciben como Predicate (¿tiene este nodo?) en vez de un
 * jugador de Bukkit: así esta lógica se puede probar sin servidor.
 */
public class CommandRegistry {

    /** Reservado: lo resuelve CcCommand. */
    static final String HELP = "help";

    private final Map<String, SubCommand> commands = new TreeMap<>();

    /** Lo llaman los módulos en su onEnable. */
    public void register(SubCommand command) {
        if (command == null) {
            throw new IllegalArgumentException("El subcomando no puede ser null.");
        }
        String name = command.getName();
        if (name == null || name.isBlank() || !name.equals(name.toLowerCase(Locale.ROOT)) || name.contains(" ")) {
            throw new IllegalArgumentException("Nombre de subcomando no válido: '" + name
                    + "' (debe ir en minúsculas y sin espacios).");
        }
        if (name.equals(HELP)) {
            throw new IllegalArgumentException("El subcomando 'help' está reservado para la ayuda de /cc.");
        }
        SubCommand previous = commands.putIfAbsent(name, command);
        if (previous != null) {
            throw new IllegalStateException("Ya hay un subcomando /cc " + name + " ("
                    + previous.getClass().getSimpleName() + ").");
        }
    }

    /** Busca un subcomando por nombre, sin distinguir mayúsculas. */
    public Optional<SubCommand> find(String name) {
        return Optional.ofNullable(commands.get(name.toLowerCase(Locale.ROOT)));
    }

    /** Subcomandos que puede usar quien tenga los permisos indicados, por orden alfabético. */
    public List<SubCommand> available(Predicate<String> hasPermission) {
        // TreeMap ya los guarda ordenados por nombre.
        return commands.values().stream()
                .filter(command -> canUse(command, hasPermission))
                .toList();
    }

    /** Nombres (más "help") que empiezan por lo escrito, para el autocompletado. */
    public List<String> suggestNames(String typed, Predicate<String> hasPermission) {
        String prefix = typed.toLowerCase(Locale.ROOT);
        List<String> names = new ArrayList<>();
        names.add(HELP);
        available(hasPermission).forEach(command -> names.add(command.getName()));
        names.removeIf(name -> !name.startsWith(prefix));
        names.sort(null);
        return names;
    }

    public static boolean canUse(SubCommand command, Predicate<String> hasPermission) {
        String permission = command.getPermission();
        return permission == null || hasPermission.test(permission);
    }
}
