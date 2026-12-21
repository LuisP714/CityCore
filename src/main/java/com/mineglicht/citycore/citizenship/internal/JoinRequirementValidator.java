package com.mineglicht.citycore.citizenship.internal;

import java.util.UUID;
import java.util.function.LongSupplier;

import com.mineglicht.citycore.jp.api.JpService;

/**
 * Quién puede elegir ciudad en la GUI (paso 4.3).
 *
 * Puede elegir quien nunca ha tenido ciudad (un jugador que la perdió solo la
 * recupera si se la asigna un administrador) y tiene la selección desbloqueada.
 *
 * El requisito de JP (citizenship.join-requirement) es un mínimo: se comprueba el
 * saldo con JpService.meets y no se descuenta nada. La primera vez que se cumple,
 * la selección queda desbloqueada para siempre: si luego gasta JP minando o
 * fabricando y baja del requisito, puede seguir eligiendo ("no tendrá que volver a
 * reunir los JP"). La capacidad de cada ciudad la comprueba join al elegir.
 *
 * Se usa desde el hilo principal.
 */
public class JoinRequirementValidator {

    private final CitizenshipServiceImpl citizenship;
    private final JpService jp;
    private final LongSupplier requirement;

    /** @param requirement citizenship.join-requirement, leído en cada uso (cambia con /cc reload) */
    public JoinRequirementValidator(CitizenshipServiceImpl citizenship, JpService jp, LongSupplier requirement) {
        this.citizenship = citizenship;
        this.jp = jp;
        this.requirement = requirement;
    }

    /** true si el jugador puede elegir ciudad ahora. Si acaba de llegar al requisito, lo desbloquea. */
    public boolean canSelect(UUID playerId) {
        if (citizenship.hasHadCity(playerId)) {
            return false;
        }
        return citizenship.isSelectionUnlocked(playerId) || tryUnlock(playerId);
    }

    /**
     * Desbloquea la selección si el saldo llega al requisito. Devuelve true solo si se
     * desbloqueó en esta llamada (para avisar al jugador una vez).
     */
    public boolean tryUnlock(UUID playerId) {
        if (citizenship.hasHadCity(playerId) || citizenship.isSelectionUnlocked(playerId)
                || !jp.isLoaded(playerId) || !jp.meets(playerId, requirement.getAsLong())) {
            return false;
        }
        return citizenship.unlockSelection(playerId);
    }
}
