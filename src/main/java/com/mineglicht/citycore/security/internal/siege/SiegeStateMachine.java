package com.mineglicht.citycore.security.internal.siege;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Qué ciudades están en asedio y sus transiciones. Lógica pura, sin Bukkit (se prueba sola).
 *
 * Un asedio empieza con el primer golpe y termina de UNA sola forma: ganan los
 * atacantes, ganan los defensores o se cancela. Cada transición devuelve el asedio
 * solo si seguía en curso; así, si el Gólem principal muere justo cuando vence el
 * temporizador, gana el primero que llegue y el otro no hace nada.
 *
 * Solo en memoria: la especificación cancela los asedios al reiniciar el servidor.
 */
public class SiegeStateMachine {

    /** Un asedio en curso. */
    public record Siege(UUID cityId, UUID firstAttacker) {
    }

    private final Map<UUID, Siege> active = new HashMap<>();

    /** Empieza un asedio. false si esa ciudad ya tenía uno (un segundo "primer golpe" no reinicia nada). */
    public boolean start(UUID cityId, UUID firstAttacker) {
        return active.putIfAbsent(cityId, new Siege(cityId, firstAttacker)) == null;
    }

    public boolean isUnderSiege(UUID cityId) {
        return active.containsKey(cityId);
    }

    public Optional<Siege> get(UUID cityId) {
        return Optional.ofNullable(active.get(cityId));
    }

    /** Ciudades con un asedio en curso (copia). */
    public Set<UUID> cities() {
        return Set.copyOf(active.keySet());
    }

    /** Murió el Gólem principal: ganan los atacantes. Vacío si no había asedio en curso. */
    public Optional<Siege> attackersWin(UUID cityId) {
        return end(cityId);
    }

    /** Venció el temporizador de ataque: ganan los defensores. Vacío si no había asedio en curso. */
    public Optional<Siege> defendersWin(UUID cityId) {
        return end(cityId);
    }

    /** Se cancela sin vencedor (administrador o reinicio, paso 5.6). Vacío si no había asedio en curso. */
    public Optional<Siege> cancel(UUID cityId) {
        return end(cityId);
    }

    private Optional<Siege> end(UUID cityId) {
        return Optional.ofNullable(active.remove(cityId));
    }
}
