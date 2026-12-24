package com.mineglicht.citycore.security.internal.siege;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.logging.Logger;

import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

import com.mineglicht.citycore.cities.api.City;
import com.mineglicht.citycore.cities.api.CityService;
import com.mineglicht.citycore.cities.api.CityState;
import com.mineglicht.citycore.cities.api.StateChange;
import com.mineglicht.citycore.cities.api.events.CityStateChanged;
import com.mineglicht.citycore.core.timer.PersistentTimerService;
import com.mineglicht.citycore.security.api.SiegeService;
import com.mineglicht.citycore.security.api.events.SiegeCancelled;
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
 * - Cancelaciones (paso 5.6): un administrador pone la ciudad Inactiva o Bloqueada, se
 *   elimina, o se reinicia el servidor: sin vencedor, temporizadores detenidos y defensas
 *   restauradas.
 */
public class SiegeManager implements SiegeService, Listener {

    /** En qué fase del ciclo del asedio está una ciudad (para /cc siege). */
    public enum Phase {
        NONE, SIEGE, VULNERABLE, RECOVERING
    }

    /** Fase y tiempo que le queda a su temporizador (vacío en NONE). */
    public record Status(Phase phase, Optional<Duration> remaining) {
    }

    /** Aviso a todo el servidor (jugadores conectados y consola) con una clave de messages.yml. */
    public interface Broadcast {
        void send(String key, Object... values);
    }

    /** Tipo del temporizador de ataque en PersistentTimerService. */
    static final String TIMER_TYPE = "siege-attack";
    private static final String TIMER_PREFIX = "siege:";

    /** Motivos de SiegeCancelled. */
    public static final String REASON_ADMIN = "admin";
    public static final String REASON_RESTART = "reinicio";
    public static final String REASON_DELETED = "ciudad eliminada";

    private final SiegeStateMachine machine = new SiegeStateMachine();
    private final CityService cities;
    private final PersistentTimerService timers;
    private final VulnerabilityService vulnerability;
    private final RecoveryService recovery;
    private final Broadcast broadcast;
    private final Consumer<Event> events;
    private final Logger logger;
    private final IntSupplier attackSeconds;
    private final Consumer<UUID> healGolems;

    /**
     * @param attackSeconds duración del temporizador de ataque (siege.attack-timer), leída en cada asedio
     * @param healGolems    cura a los Gólems vivos de una ciudad (al restaurar sus defensas)
     */
    public SiegeManager(CityService cities, PersistentTimerService timers, VulnerabilityService vulnerability,
                        RecoveryService recovery, Broadcast broadcast, Consumer<Event> events, Logger logger,
                        IntSupplier attackSeconds, Consumer<UUID> healGolems) {
        this.cities = cities;
        this.timers = timers;
        this.vulnerability = vulnerability;
        this.recovery = recovery;
        this.broadcast = broadcast;
        this.events = events;
        this.logger = logger;
        this.attackSeconds = attackSeconds;
        this.healGolems = healGolems;
        timers.registerHandler(TIMER_TYPE, this::onAttackTimerExpired);
    }

    @Override
    public boolean isUnderSiege(UUID cityId) {
        return machine.isUnderSiege(cityId);
    }

    /** Fase del ciclo del asedio de una ciudad y el tiempo que le queda (paso 5.7). */
    public Status status(UUID cityId) {
        if (machine.isUnderSiege(cityId)) {
            return new Status(Phase.SIEGE, timers.remaining(timerId(cityId)));
        }
        if (vulnerability.isVulnerable(cityId)) {
            return new Status(Phase.VULNERABLE, vulnerability.remaining(cityId));
        }
        if (recovery.isRecovering(cityId)) {
            return new Status(Phase.RECOVERING, recovery.remaining(cityId));
        }
        return new Status(Phase.NONE, Optional.empty());
    }

    /** Golpe que cuenta (del AttackListener): si la ciudad estaba Activa, empieza el asedio. */
    public void onHit(City city, int slot, Player attacker, AttackListener.Outcome outcome) {
        if (outcome == AttackListener.Outcome.START_ATTACK) {
            start(city.id(), city.name(), attacker.getUniqueId(), attacker.getName());
        }
    }

    /** Empieza el asedio de una ciudad Activa (público también para las pruebas). */
    public void start(UUID cityId, String cityName, UUID attackerId, String attackerName) {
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

    // ---------------------------------------------------------------- cancelaciones (paso 5.6)

    /** Un administrador pone la ciudad Inactiva o Bloqueada: se cancela lo que tenga en curso. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onStateChanged(CityStateChanged event) {
        CityState state = event.getNewState();
        if (event.getCause() == StateChange.Cause.ADMIN
                && (state == CityState.INACTIVE || state == CityState.BLOCKED)) {
            cancel(event.getCityId(), REASON_ADMIN, true, true);
        }
    }

    /**
     * Cancela sin vencedor el asedio, la vulnerabilidad y la recuperación de una ciudad.
     * No cambia el estado (eso lo hizo quien canceló). Si había asedio o vulnerabilidad, se
     * restauran las defensas: protección de la ciudad y Gólems curados (los muertos ya
     * reaparecen solos). SiegeCancelled solo si había un asedio sin resolver: en la
     * vulnerabilidad ya hubo vencedor (SiegeEnded).
     *
     * @param restoreProtection false si la región ya no existe (ciudad eliminada)
     * @param announce          avisar a todo el servidor
     * @return true si había asedio o vulnerabilidad
     */
    public boolean cancel(UUID cityId, String reason, boolean restoreProtection, boolean announce) {
        boolean siege = machine.cancel(cityId).isPresent();
        if (siege) {
            timers.cancel(timerId(cityId));
        }
        boolean vulnerable = vulnerability.cancel(cityId, restoreProtection);
        recovery.cancel(cityId);
        if (!siege && !vulnerable) {
            return false;
        }
        healGolems.accept(cityId);
        String name = cities.getCity(cityId).map(City::name).orElse(cityId.toString());
        if (announce) {
            broadcast.send("siege.cancelled", "city", name);
        }
        if (siege) {
            events.accept(new SiegeCancelled(cityId, reason));
        }
        logger.info("Asedio a " + name + " cancelado sin vencedor (" + reason + ").");
        return true;
    }

    /**
     * Al arrancar: ningún asedio ni vulnerabilidad sobrevive a un reinicio.
     * - Todas las ciudades recuperan la protección (región y casas de los jugadores).
     * - Una ciudad En guerra pasa a Activa, sin vencedor (SiegeCancelled "reinicio").
     * - Una ciudad En recuperación sin temporizador pasa a Activa (no se sabe cuánto le quedaba).
     */
    public void recoverAfterRestart() {
        for (City city : cities.getCities()) {
            if (city.pendingDeletion()) {
                continue; // la termina de eliminar SYS-01
            }
            vulnerability.ensureProtected(city.id());
            if (city.state() == CityState.AT_WAR) {
                if (cities.setState(city.id(), CityState.ACTIVE, StateChange.Cause.SYSTEM)
                        == StateChange.Result.CHANGED) {
                    healGolems.accept(city.id());
                    events.accept(new SiegeCancelled(city.id(), REASON_RESTART));
                    logger.info(city.name() + " estaba En guerra al reiniciar: asedio cancelado sin vencedor, vuelve a Activa.");
                }
            } else if (city.state() == CityState.RECOVERING && !recovery.isRecovering(city.id())) {
                if (cities.setState(city.id(), CityState.ACTIVE, StateChange.Cause.SYSTEM)
                        == StateChange.Result.CHANGED) {
                    logger.info(city.name() + " estaba En recuperación sin temporizador: vuelve a Activa.");
                }
            }
        }
    }

    private static String timerId(UUID cityId) {
        return TIMER_PREFIX + cityId;
    }
}
