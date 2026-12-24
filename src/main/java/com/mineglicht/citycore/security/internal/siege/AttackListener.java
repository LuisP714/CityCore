package com.mineglicht.citycore.security.internal.siege;

import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;

import com.mineglicht.citycore.cities.api.City;
import com.mineglicht.citycore.cities.api.CityService;
import com.mineglicht.citycore.cities.api.CityState;
import com.mineglicht.citycore.core.message.MessageService;
import com.mineglicht.citycore.security.api.SiegeService;
import com.mineglicht.citycore.security.internal.golem.GolemManager;
import com.mineglicht.citycore.security.internal.golem.GolemRepository.Key;

import net.kyori.adventure.text.Component;

/**
 * Detección del ataque (paso 5.3): decide qué golpe de un jugador a un Gólem cuenta.
 *
 * - Un ciudadano nunca daña a los Gólems de su propia ciudad.
 * - Ciudad Activa: el golpe inicia un ataque.
 * - Asedio en curso (temporizador de ataque corriendo) y ciudad En guerra: el golpe cuenta.
 * - En cualquier otro caso (En recuperación, Inactiva, Bloqueada, en eliminación,
 *   o En guerra con el asedio ya resuelto) los Gólems son invulnerables a jugadores.
 *
 * El daño sin jugador responsable ya lo cancela GolemManager. SYS-04 tiene la última
 * palabra sobre sus Gólems: si el golpe cuenta, se permite aunque otro plugin (por
 * ejemplo, la protección de WorldGuard) lo hubiera cancelado. Solo afecta a golpes de
 * jugadores a nuestros Gólems.
 */
public class AttackListener implements Listener {

    /** Qué hacer con el golpe de un jugador a un Gólem. */
    public enum Outcome {
        /** Ciudadano de la ciudad del Gólem: se cancela. */
        OWN_CITY,
        /** Ciudad Activa: se permite e inicia un ataque. */
        START_ATTACK,
        /** Asedio en curso: se permite. */
        SIEGE_HIT,
        /** La ciudad no se puede atacar ahora: se cancela. */
        INVULNERABLE
    }

    /** Recibe los golpes que cuentan (en el paso 5.4, el asedio). */
    public interface HitHandler {
        void onHit(City city, int slot, Player attacker, Outcome outcome);
    }

    private final GolemManager golems;
    private final CityService cities;
    private final SiegeService sieges;
    private final MessageService messages;
    private final HitHandler hits;

    public AttackListener(GolemManager golems, CityService cities, SiegeService sieges, MessageService messages,
                          HitHandler hits) {
        this.golems = golems;
        this.cities = cities;
        this.sieges = sieges;
        this.messages = messages;
        this.hits = hits;
    }

    /** Las reglas, sin servidor (para las pruebas). */
    public static Outcome decide(boolean attackerIsCitizen, CityState state, boolean pendingDeletion,
                                 boolean underSiege) {
        if (attackerIsCitizen) {
            return Outcome.OWN_CITY;
        }
        if (pendingDeletion) {
            return Outcome.INVULNERABLE;
        }
        // Solo si la ciudad sigue En guerra: si un admin la puso Inactiva en mitad del asedio,
        // sus Gólems ya son invulnerables.
        if (underSiege && state == CityState.AT_WAR) {
            return Outcome.SIEGE_HIT;
        }
        return state == CityState.ACTIVE ? Outcome.START_ATTACK : Outcome.INVULNERABLE;
    }

    /** HIGH y sin ignoreCancelled: así puede permitir un golpe que otro plugin canceló antes. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onDamage(EntityDamageEvent event) {
        Optional<Key> golem = golems.golemOf(event.getEntity().getUniqueId());
        if (golem.isEmpty() || !(event.getDamageSource().getCausingEntity() instanceof Player attacker)) {
            return;
        }
        UUID cityId = golem.get().cityId();
        Optional<City> maybeCity = cities.getCity(cityId);
        if (maybeCity.isEmpty()) {
            event.setCancelled(true); // ciudad que ya no existe: su Gólem se borrará
            return;
        }
        City city = maybeCity.get();
        boolean citizen = cities.getCityByPlayer(attacker.getUniqueId())
                .map(own -> own.id().equals(cityId))
                .orElse(false);
        Outcome outcome = decide(citizen, city.state(), city.pendingDeletion(), sieges.isUnderSiege(cityId));
        switch (outcome) {
            case OWN_CITY -> {
                event.setCancelled(true);
                messages.actionBar(attacker, "golem.own-city");
            }
            case INVULNERABLE -> {
                event.setCancelled(true);
                messages.actionBar(attacker, "golem.invulnerable", "city", city.name(), "state", stateName(city));
            }
            case START_ATTACK, SIEGE_HIT -> {
                event.setCancelled(false);
                hits.onHit(city, golem.get().slot(), attacker, outcome);
            }
        }
    }

    /** Estado para mostrar: state.active, state.at-war... (mismas claves que /cc info). */
    private Component stateName(City city) {
        if (city.pendingDeletion()) {
            return messages.get("state.deleting");
        }
        return messages.get("state." + city.state().name().toLowerCase(Locale.ROOT).replace('_', '-'));
    }
}
