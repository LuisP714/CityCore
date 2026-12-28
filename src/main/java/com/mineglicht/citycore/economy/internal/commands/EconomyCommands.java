package com.mineglicht.citycore.economy.internal.commands;

import java.util.Optional;
import java.util.function.Supplier;

import org.bukkit.OfflinePlayer;
import org.bukkit.Server;
import org.bukkit.entity.Player;

import com.mineglicht.citycore.cities.api.City;
import com.mineglicht.citycore.cities.api.CityService;
import com.mineglicht.citycore.core.admin.AdminPermission;

/** Utilidades comunes de los comandos de economía. */
final class EconomyCommands {

    /** Ver el saldo de otros jugadores y mover dinero del tesoro. */
    static final String ADMIN_PERMISSION = AdminPermission.admin("treasury");

    private EconomyCommands() {
    }

    /**
     * Jugador conectado, o que haya entrado alguna vez (sin consultar a Mojang:
     * getOfflinePlayer(nombre) podría bloquear el servidor).
     */
    static Optional<OfflinePlayer> findPlayer(Server server, String name) {
        Player online = server.getPlayerExact(name);
        if (online != null) {
            return Optional.of(online);
        }
        OfflinePlayer cached = server.getOfflinePlayerIfCached(name);
        return cached != null && cached.hasPlayedBefore() ? Optional.of(cached) : Optional.empty();
    }

    static String nameOf(OfflinePlayer player, String typed) {
        return player.getName() == null ? typed : player.getName();
    }

    /**
     * Ciudad por su clave, o vacío si no existe (o el módulo de ciudades no está).
     * La economía no depende del módulo de ciudades (sería un círculo: las ciudades
     * dependen de la economía); por eso CityService se pide en cada uso, cuando ya
     * están todos los módulos activos.
     */
    static Optional<City> findCity(Supplier<Optional<CityService>> cities, String key) {
        return cities.get().flatMap(service -> service.getCityByKey(key)); // ya ignora mayúsculas
    }

    /** Cantidad entera de 1 o más, o vacío si no lo es. */
    static Optional<Long> parseAmount(String text) {
        try {
            long value = Long.parseLong(text);
            return value >= 1 ? Optional.of(value) : Optional.empty();
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }
}
