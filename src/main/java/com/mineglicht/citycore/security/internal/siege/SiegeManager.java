package com.mineglicht.citycore.security.internal.siege;

import java.time.Duration;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.logging.Logger;

import org.bukkit.entity.Player;
import org.bukkit.event.Event;

import com.mineglicht.citycore.cities.api.City;
import com.mineglicht.citycore.cities.api.CityService;
import com.mineglicht.citycore.cities.api.CityState;
import com.mineglicht.citycore.cities.api.StateChange;
import com.mineglicht.citycore.core.timer.PersistentTimerService;
import com.mineglicht.citycore.security.api.SiegeService;
import com.mineglicht.citycore.security.api.events.SiegeEnded;
import com.mineglicht.citycore.security.api.events.SiegeStarted;
import com.mineglicht.citycore.security.internal.RecoveryService;
import com.mineglicht.citycore.security.internal.VulnerabilityService;
import com.mineglicht.citycore.security.internal.golem.GolemFactory;

/**
 * Asedios (pasos 5.4 y 5.5). Todo en el hilo principal.
 *
 * - Primer golpe a un Gólem de una ciudad Activa: En guerra + temporizador de ataque
 *   (no persistente) + SiegeStarted + aviso a todo el servidor.
 * - Muere el Gólem principal antes de tiempo: ganan los atacantes → vulnerabilidad
 *   (VulnerabilityService), y después recuperación.
 * - Vence el temporizador con el principal vivo: ganan los defensores → recuperación
 *   (RecoveryService).
 * - Mientras dura el asedio los Gólems muertos no reaparecen; el principal tampoco
 *   mientras dura la vulnerabilidad.
 */
public class SiegeManager implements SiegeService {

    /** Aviso a todo el servidor (jugadores conectados y consola) con una clave de messages.yml. */
    public interface Broadcast {
        void send(String key, Object... values);
    }

    /** Tipo del temporizador de ataque en PersistentTimerService. */
    static final String TIMER_TYPE = "siege-attack";
    private static final String TIMER_PREFIX = "siege:";

    private final SiegeStateMachine machine = new SiegeStateMachine();
    private final CityService cities;
    private final PersistentTimerService timers;
    private final VulnerabilityService vulnerability;
    private final RecoveryService recovery;
    private final Broadcast broadcast;
    private final Consumer<Event> events;
    private final Logger logger;
    private final IntSupplier attackSeconds;

    /** @param attackSeconds duración del temporizador de ataque (siege.attack-timer), leída en cada asedio */
    public SiegeManager(CityService cities, PersistentTimerService timers, VulnerabilityService vulnerability,
                        RecoveryService recovery, Broadcast broadcast, Consumer<Event> events, Logger logger,
                        IntSupplier attackSeconds) {
        this.cities = cities;
        this.timers = timers;
        this.vulnerability = vulnerability;
        this.recovery = recovery;
        this.broadcast = broadcast;
        this.events = events;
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
            start(city.id(), city.name(), attacker.getUniqueId(), attacker.getName());
        }
    }

    /** Empieza el asedio de una ciudad Activa. */
    void start(UUID cityId, String cityName, UUID attackerId, String attackerName) {
        if (machine.isUnderSiege(cityId)) {
            return;
        }
        StateChange.Result result = cities.setState(cityId, CityState.AT_WAR, StateChange.Cause.SYSTEM);
        if (result != StateChange.Result.CHANGED) {
            logger.warning("No empezó el asedio de " + cityName + ": no se pudo poner En guerra (" + result + ").");
            return;
        }
        machine.start(cityId, attackerId);
        int seconds = attackSeconds.getAsInt();
        String timerId = timerId(cityId);
        timers.cancel(timerId); // por si quedara uno de antes
        timers.start(timerId, TIMER_TYPE, Duration.ofSeconds(seconds), false);

        events.accept(new SiegeStarted(cityId, attackerId));
        broadcast.send("siege.started", "city", cityName, "attacker", attackerName, "minutes", (seconds + 59) / 60);
        logger.info("Asedio a " + cityName + " iniciado por " + attackerName + " (" + seconds + " s).");
    }

    /** Muere un Gólem (de GolemManager). Si es el principal y hay asedio, ganan los atacantes. */
    public void onGolemDeath(UUID cityId, int slot) {
        if (slot == GolemFactory.MAIN_SLOT && machine.attackersWin(cityId).isPresent()) {
            timers.cancel(timerId(cityId));
            finish(cityId, SiegeEnded.Result.ATTACKERS_WIN);
        }
    }

    /**
     * ¿Debe esperar este Gólem para reaparecer? Todos mientras dura el asedio; el
     * principal, también mientras dura la vulnerabilidad.
     */
    public boolean holdsRespawn(UUID cityId, int slot) {
        return machine.isUnderSiege(cityId)
                || (slot == GolemFactory.MAIN_SLOT && vulnerability.isVulnerable(cityId));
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
        if (result == SiegeEnded.Result.ATTACKERS_WIN) {
            broadcast.send("siege.ended.attackers-win", "city", name);
            vulnerability.start(cityId); // sigue En guerra; después, la recuperación
        } else {
            broadcast.send("siege.ended.defenders-win", "city", name);
            recovery.start(cityId, result);
        }
        events.accept(new SiegeEnded(cityId, result));
        logger.info("Asedio a " + name + " terminado: " + result + ".");
    }

    private static String timerId(UUID cityId) {
        return TIMER_PREFIX + cityId;
    }
}
