package com.mineglicht.citycore.infection.internal;

import java.util.function.DoubleSupplier;

import com.mineglicht.citycore.infection.internal.InfectionSettings.Chances;

/** Elige el tier de una aparición con la tabla de probabilidades (chances de infection.yml). */
public final class TierRoller {

    private TierRoller() {
    }

    /**
     * @param random número al azar entre 0 (incluido) y 1 (excluido)
     * @return 0 (normal) o 1 a 3
     */
    public static int roll(InfectionSettings settings, int score, DoubleSupplier random) {
        Chances chances = settings.chances().floorEntry(Math.max(0, score)).getValue();
        double dice = random.getAsDouble() * 100;
        // De más fuerte a más débil: tier 3 ocupa el primer tramo, luego 2 y 1; el resto, normal.
        if (dice < chances.tier3()) {
            return 3;
        }
        if (dice < chances.tier3() + chances.tier2()) {
            return 2;
        }
        if (dice < chances.tier3() + chances.tier2() + chances.tier1()) {
            return 1;
        }
        return 0;
    }
}
