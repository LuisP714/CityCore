package com.mineglicht.citycore.ability.api;

import java.util.Objects;
import java.util.function.Predicate;

import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;

/**
 * Con qué datos se lanza una habilidad. La habilidad no sabe si quien la lanza es
 * un Gólem, un infectado o un jugador: solo usa estos datos.
 *
 * @param caster  quien la lanza (vivo, en un mundo cargado)
 * @param target  objetivo principal, si lo hay (por ejemplo, el atacante que acaba de golpear); puede ser null
 * @param trigger lo que la provocó, si lo hay (por ejemplo, el proyectil que le alcanzó); puede ser null
 * @param isEnemy regla de quién es enemigo de quien la lanza (la decide quien la dispara:
 *                para el Gólem, los atacantes que no son ciudadanos; para un infectado, los jugadores)
 * @param isAlly  regla de quién es aliado (para Curación: para el Gólem, los Gólems de su ciudad).
 *                Por defecto, nadie
 */
public record AbilityContext(LivingEntity caster, LivingEntity target, Entity trigger, Predicate<Entity> isEnemy,
                             Predicate<Entity> isAlly) {

    private static final Predicate<Entity> NOBODY = entity -> false;

    public AbilityContext {
        Objects.requireNonNull(caster, "caster");
        Objects.requireNonNull(isEnemy, "isEnemy");
        Objects.requireNonNull(isAlly, "isAlly");
    }

    /** Sin aliados. */
    public AbilityContext(LivingEntity caster, LivingEntity target, Entity trigger, Predicate<Entity> isEnemy) {
        this(caster, target, trigger, isEnemy, NOBODY);
    }

    /** Sin objetivo ni causa ni aliados: habilidades de zona o lanzadas cada cierto tiempo. */
    public static AbilityContext of(LivingEntity caster, Predicate<Entity> isEnemy) {
        return new AbilityContext(caster, null, null, isEnemy);
    }

    /** Copia con la regla de aliados. */
    public AbilityContext withAllies(Predicate<Entity> allies) {
        return new AbilityContext(caster, target, trigger, isEnemy, allies);
    }

    /** true si la entidad es enemiga (nunca quien la lanza). */
    public boolean enemy(Entity entity) {
        return entity != null && !entity.equals(caster) && isEnemy.test(entity);
    }

    /** true si la entidad es aliada (nunca quien la lanza ni un enemigo). */
    public boolean ally(Entity entity) {
        return entity != null && !entity.equals(caster) && !enemy(entity) && isAlly.test(entity);
    }
}
