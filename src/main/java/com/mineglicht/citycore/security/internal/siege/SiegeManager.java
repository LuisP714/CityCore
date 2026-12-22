package com.mineglicht.citycore.security.internal.siege;

import java.time.Duration;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.logging.Logger;

import org.bukkit.Server;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;

import com.mineglicht.citycore.cities.api.City;
import com.mineglicht.citycore.cities.api.CityService;
import com.mineglicht.citycore.cities.api.CityState;
import com.mineglicht.citycore.cities.api.StateChange;
import com.mineglicht.citycore.core.message.MessageService;
import com.mineglicht.citycore.core.timer.PersistentTimerService;
import com.mineglicht.citycore.security.api.SiegeService;
import com.mineglicht.citycore.security.api.events.SiegeEnded;
import com.mineglicht.citycore.security.api.events.SiegeStarted;
import com.mineglicht.citycore.security.internal.golem.GolemFactory;

/**
 * Asedios (paso 5.4). Todo en el hilo principal.
 *
 * - Primer golpe a un Gólem de una ciudad Activa: En guerra + temporizador de ataque
 *   (no persistente) + SiegeStarted + aviso a todo el servidor.
 * - Muere el Gólem principal antes de tiempo: ganan los atacantes.
 * - Vence el temporizador con el principal vivo: ganan los defensores.
 * - Mientras dura el asedio, los Gólems muertos no reaparecen.
 *
 * PROVISIONAL hasta el paso 5.5: al terminar, gane quien gane, la ciudad pasa a En
 * recuperación y los Gólems reaparecen (aún sin vulnerabilidad ni cooldown).
 */
public class SiegeManager implements SiegeService {

    /** Tipo del temporizador de ataque en PersistentTimerService. */
    static final String TIMER_TYPE = "siege-attack";
    private static final String TIMER_PREFIX = "siege:";

    private final SiegeStateMachine machine = new SiegeStateMachine();
    private final CityService cities;
    private final PersistentTimerService timers;
    private final MessageService messages;
    private final Consumer<Event> events;
    private final Server server;
    private final Logger logger;
    private final IntSupplier attackSeconds;

    /** @param attackSeconds duración del temporizador de ataque (siege.attack-timer), leída en cada asedio */
    public SiegeManager(CityService cities, PersistentTimerService timers, MessageService messages,
                        Consumer<Event> events, Server server, Logger logger, IntSupplier attackSeconds) {
        this.cities = cities;
        this.timers = timers;
        this.messages = messages;
        this.events = events;
        this.server = server;
        this.logger = logger;
        this.attackSeconds = attackSeconds;
        timers.registerHandler(TIMER_TYPE, this::onAttackTimerExpired);
    }

    @Override
    public boolean isUnderSiege(UUID cityId) {
        return machine.isUnderSiege(cityId);
    }

    /** Golpe que cuenta (del AttackListener): si la ciudad estaba Activa, empieza el asedio. */
    public void onHit(City city, int slot, Player attacker, AttackListener.Outcome outcome) {
        if (outcome == AttackListener.Outcome.START_ATTACK) {
            start(city, attacker);
        }
    }

    private void start(City city, Player attacker) {
        if (machine.isUnderSiege(city.id())) {
            return;
        }
        StateChange.Result result = cities.setState(city.id(), CityState.AT_WAR, StateChange.Cause.SYSTEM);
        if (result != StateChange.Result.CHANGED) {
            logger.warning("No empezó el asedio de " + city.name() + ": no se pudo poner En guerra (" + result + ").");
            return;
        }
        machine.start(city.id(), attacker.getUniqueId());
        int seconds = attackSeconds.getAsInt();
        String timerId = timerId(city.id());
        timers.cancel(timerId); // por si quedara uno de antes
        timers.start(timerId, TIMER_TYPE, Duration.ofSeconds(seconds), false);

        events.accept(new SiegeStarted(city.id(), attacker.getUniqueId()));
        broadcast("siege.started", "city", city.name(), "attacker", attacker.getName(),
                "minutes", (seconds + 59) / 60);
        logger.info("Asedio a " + city.name() + " iniciado por " + attacker.getName() + " (" + seconds + " s).");
    }

    /** Muere un Gólem (de GolemManager). Si es el principal y hay asedio, ganan los atacantes. */
    public void onGolemDeath(UUID cityId, int slot) {
        if (slot == GolemFactory.MAIN_SLOT && machine.attackersWin(cityId).isPresent()) {
            timers.cancel(timerId(cityId));
            finish(cityId, SiegeEnded.Result.ATTACKERS_WIN);
        }
    }

    /** ¿Debe esperar este Gólem para reaparecer? Mientras dura el asedio, sí. */
    public boolean holdsRespawn(UUID cityId, int slot) {
        return machine.isUnderSiege(cityId);
    }

    private void onAttackTimerExpired(String timerId) {
        UUID cityId;
        try {
            cityId = UUID.fromString(timerId.substring(TIMER_PREFIX.length()));
        } catch (IllegalArgumentException | IndexOutOfBoundsException e) {
            logger.warning("Temporizador de asedio con id inválido: " + timerId);
            return;
        }
        if (machine.defendersWin(cityId).isPresent()) {
            finish(cityId, SiegeEnded.Result.DEFENDERS_WIN);
        }
    }

    private void finish(UUID cityId, SiegeEnded.Result result) {
        String name = cities.getCity(cityId).map(City::name).orElse(cityId.toString());
        // PROVISIONAL hasta el paso 5.5: directamente a En recuperación (sin vulnerabilidad ni cooldown).
        StateChange.Result change = cities.setState(cityId, CityState.RECOVERING, StateChange.Cause.SYSTEM);
        if (change != StateChange.Result.CHANGED) {
            logger.warning("Asedio a " + name + " terminado, pero no se pudo poner En recuperación (" + change + ").");
        }
        events.accept(new SiegeEnded(cityId, result));
        if (result == SiegeEnded.Result.ATTACKERS_WIN) {
            broadcast("siege.ended.attackers-win", "city", name);
        } else {
            broadcast("siege.ended.defenders-win", "city", name);
        }
        logger.info("Asedio a " + name + " terminado: " + result + ".");
    }

    /** Un aviso a todos los jugadores conectados y a la consola. */
    private void broadcast(String key, Object... values) {
        for (Player player : server.getOnlinePlayers()) {
            messages.send(player, key, values);
        }
        messages.send(server.getConsoleSender(), key, values);
    }

    private static String timerId(UUID cityId) {
        return TIMER_PREFIX + cityId;
    }
}
