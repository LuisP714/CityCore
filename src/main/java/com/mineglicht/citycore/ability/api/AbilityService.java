package com.mineglicht.citycore.ability.api;

import java.util.Set;
import java.util.UUID;

import org.bukkit.entity.Entity;

/**
 * Sistema de habilidades (paso 9.2). Se obtiene del ServiceRegistry. Hilo principal.
 *
 * Quien dispara una habilidad (el Gólem en security/, un infectado en infection/)
 * decide CUÁNDO; este sistema se encarga de lo común: enfriamiento, aviso previo
 * (sonido y partículas un instante antes), el efecto, y limpiar los bloques y
 * entidades temporales que deje.
 */
public interface AbilityService {

    /**
     * Lanza una habilidad si no está en enfriamiento para quien la lanza.
     * El efecto ocurre tras el aviso previo configurado (o al momento si es 0).
     *
     * @param abilityId id de la habilidad en abilities.yml (por ejemplo "muro")
     */
    CastResult cast(String abilityId, AbilityContext context);

    /** true si quien la lanza puede usarla ya (existe y no está en enfriamiento). */
    boolean isReady(UUID casterId, String abilityId);

    /** Milisegundos que faltan de enfriamiento (0 si está lista). */
    long remainingCooldownMillis(UUID casterId, String abilityId);

    /** Olvida los enfriamientos de quien la lanza (por ejemplo, al terminar un asedio). */
    void clearCooldowns(UUID casterId);

    /** Habilidades disponibles: programadas y configuradas en abilities.yml. */
    Set<String> abilityIds();

    /**
     * true si la entidad la creó una habilidad (invocaciones, nubes...). Sirve para que
     * otros sistemas las ignoren: por ejemplo, que el Gólem no ataque a sus propias invocaciones.
     */
    boolean isAbilityEntity(Entity entity);
}
