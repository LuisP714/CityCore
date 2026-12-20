package com.mineglicht.citycore.core.admin;

import org.bukkit.command.CommandSender;

/**
 * Nodos de permiso de CityCore.
 *
 * PROVISIONAL: la especificación deja pendientes la sintaxis y los niveles de
 * acceso de los comandos administrativos. Por ahora:
 * - citycore.&lt;subcomando&gt;        → comandos de jugador
 * - citycore.admin.&lt;operación&gt;   → operaciones de administración (por defecto solo OP, ver plugin.yml)
 */
public final class AdminPermission {

    public static final String ROOT = "citycore";
    public static final String ADMIN = ROOT + ".admin";

    /** /cc reload */
    public static final String RELOAD = admin("reload");

    private AdminPermission() {
    }

    /** Nodo de un comando de jugador: player("expand") → "citycore.expand". */
    public static String player(String subcommand) {
        return ROOT + "." + subcommand;
    }

    /** Nodo de una operación de administración: admin("reload") → "citycore.admin.reload". */
    public static String admin(String operation) {
        return ADMIN + "." + operation;
    }

    /** true si el nodo es null (sin permiso requerido) o si quien ejecuta lo tiene. */
    public static boolean has(CommandSender sender, String node) {
        return node == null || sender.hasPermission(node);
    }
}
