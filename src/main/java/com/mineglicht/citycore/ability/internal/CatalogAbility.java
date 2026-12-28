package com.mineglicht.citycore.ability.internal;

import com.mineglicht.citycore.ability.api.AbilityContext;

/**
 * Una habilidad del catálogo (Lentitud, Muro...). Cada una lee sus propios valores
 * de abilities.yml y aplica su efecto; el enfriamiento y el aviso previo los pone
 * AbilityServiceImpl, igual para todas.
 *
 * @param <S> sus valores leídos y comprobados de abilities.yml (un record inmutable)
 */
public interface CatalogAbility<S> {

    /** Id en abilities.yml (minúsculas, por ejemplo "lentitud"). */
    String id();

    /** Lee y comprueba sus valores; lanza IllegalStateException con la clave que falla. */
    S parse(SettingsReader reader);

    /** Aplica el efecto (ya pasado el aviso previo). Hilo principal. */
    void execute(AbilityContext context, S settings, AbilityTools tools);
}
