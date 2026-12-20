package com.mineglicht.citycore.core.command;

import java.util.List;

import org.bukkit.command.CommandSender;

/**
 * Un subcomando de /cc (por ejemplo "/cc reload"). Cada módulo crea los suyos
 * y los registra en {@link CommandRegistry} durante su onEnable.
 *
 * Todos los métodos se llaman en el hilo principal.
 */
public interface SubCommand {

    /** Nombre que se escribe tras /cc, en minúsculas y sin espacios. */
    String getName();

    /**
     * Nodo de permiso necesario (ver AdminPermission), o null si cualquiera puede usarlo.
     * /cc lo comprueba antes de llamar a {@link #execute}.
     */
    default String getPermission() {
        return null;
    }

    /** Argumentos que acepta, para la ayuda. Por ejemplo "<cantidad>". Vacío si no lleva. */
    default String getUsage() {
        return "";
    }

    /** Descripción corta para /cc help. */
    String getDescription();

    /**
     * Ejecuta el subcomando.
     *
     * @param args argumentos después del nombre ("/cc expand 5" → ["5"])
     */
    void execute(CommandSender sender, String[] args);

    /** Sugerencias para Tab del argumento que se está escribiendo (el último de args). */
    default List<String> suggest(CommandSender sender, String[] args) {
        return List.of();
    }
}
