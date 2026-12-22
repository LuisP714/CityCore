package com.mineglicht.citycore.security.internal;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import java.util.function.ToIntFunction;
import java.util.logging.Logger;

import com.mineglicht.citycore.cities.api.City;
import com.mineglicht.citycore.cities.api.CityService;
import com.mineglicht.citycore.cities.api.CityState;
import com.mineglicht.citycore.cities.api.StateChange;
import com.mineglicht.citycore.core.timer.PersistentTimerService;
import com.mineglicht.citycore.security.api.events.SiegeEnded;
import com.mineglicht.citycore.security.internal.siege.SiegeManager;

/**
 * Recuperación tras un asedio (paso 5.5): la ciudad pasa a En recuperación con el
 * cooldown que toca según quién ganó, y al terminar vuelve a Activa.
 *
 * El temporizador es persistente (la especificación lo pone de ejemplo): sobrevive a
 * un reinicio con el tiempo que le quedaba. Si mientras tanto un administrador cambió
 * el estado (por ejemplo, Inactiva), al vencer no se fuerza Activa: manda el administrador.
 *
 * Mientras dura, los Gólems son invulnerables (la ciudad no está Activa) y el PvP
 * está bloqueado dentro del territorio (PvpBlockListener).
 */
public class RecoveryService {

    static final String TIMER_TYPE = "siege-recovery";
    private static final String TIMER_PREFIX = "recovery:";

    private final CityService cities;
    private final PersistentTimerService timers;
    private final SiegeManager.Broadcast broadcast;
    private final Logger logger;
    private final ToIntFunction<SiegeEnded.Result> cooldownSeconds;

    /**
     * @param cooldownSeconds duración según quién ganó (siege.cooldown-attackers-win o
     *                        siege.cooldown-defenders-win), leída al empezar cada recuperación
     */
    public RecoveryService(CityService cities, PersistentTimerService timers, SiegeManager.Broadcast broadcast,
                           Logger logger, ToIntFunction<SiegeEnded.Result> cooldownSeconds) {
        this.cities = cities;
        this.timers = timers;
        this.broadcast = broadcast;
        this.logger = logger;
        this.cooldownSeconds = cooldownSeconds;
        timers.registerHandler(TIMER_TYPE, this::onExpired);
    }

    /** Pone la ciudad En recuperación y arranca el cooldown según quién ganó. */
    public void start(UUID cityId, SiegeEnded.Result result) {
        StateChange.Result change = cities.setState(cityId, CityState.RECOVERING, StateChange.Cause.SYSTEM);
        if (change != StateChange.Result.CHANGED) {
            logger.warning("No se pudo poner En recuperación la ciudad " + name(cityId) + " (" + change + ").");
            return;
        }
        int seconds = cooldownSeconds.applyAsInt(result);
        String timerId = timerId(cityId);
        timers.cancel(timerId);
        timers.start(timerId, TIMER_TYPE, Duration.ofSeconds(seconds), true);
        logger.info(name(cityId) + " En recuperación durante " + seconds + " s.");
    }

    /** true si la ciudad tiene el cooldown corriendo. */
    public boolean isRecovering(UUID cityId) {
        return timers.isRunning(timerId(cityId));
    }

    /** Tiempo que le queda al cooldown (para /cc siege). */
    public Optional<Duration> remaining(UUID cityId) {
        return timers.remaining(timerId(cityId));
    }

    /** Detiene el cooldown sin cambiar el estado (paso 5.6: un administrador manda, o se elimina la ciudad). */
    public boolean cancel(UUID cityId) {
        return timers.cancel(timerId(cityId));
    }

    private void onExpired(String timerId) {
        UUID cityId;
        try {
            cityId = UUID.fromString(timerId.substring(TIMER_PREFIX.length()));
        } catch (IllegalArgumentException | IndexOutOfBoundsException e) {
            logger.warning("Temporizador de recuperación con id inválido: " + timerId);
            return;
        }
        if (cities.getState(cityId).orElse(null) != CityState.RECOVERING) {
            // Un administrador la cambió mientras tanto (o ya no existe): se respeta.
            logger.info("Terminó la recuperación de " + name(cityId) + ", pero ya no estaba En recuperación.");
            return;
        }
        StateChange.Result change = cities.setState(cityId, CityState.ACTIVE, StateChange.Cause.SYSTEM);
        if (change == StateChange.Result.CHANGED) {
            broadcast.send("siege.recovery.ended", "city", name(cityId));
            logger.info(name(cityId) + " vuelve a estar Activa.");
        } else {
            logger.warning("No se pudo volver a poner Activa la ciudad " + name(cityId) + " (" + change + ").");
        }
    }

    private String name(UUID cityId) {
        return cities.getCity(cityId).map(City::name).orElse(cityId.toString());
    }

    private static String timerId(UUID cityId) {
        return TIMER_PREFIX + cityId;
    }
}
