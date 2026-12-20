package com.mineglicht.citycore.core.deletion;

import java.util.ArrayList;
import java.util.List;

/**
 * Lista de los módulos que guardan datos de ciudades.
 *
 * Hace falta porque el ServiceRegistry guarda un solo servicio por tipo, y aquí
 * hay uno por módulo. Además, el módulo de ciudades no puede conocer a los demás
 * (son ellos los que dependen de él): cada módulo se apunta aquí en su onEnable
 * y el coordinador de eliminación de SYS-01 recorre la lista.
 *
 * Se usa desde el hilo principal.
 */
public class CityDataRegistry {

    private final List<CityDataParticipant> participants = new ArrayList<>();

    /** Lo llaman los módulos en su onEnable. */
    public void register(CityDataParticipant participant) {
        if (participant == null || participant.getName() == null || participant.getName().isBlank()) {
            throw new IllegalArgumentException("El participante de eliminación debe tener un nombre.");
        }
        for (CityDataParticipant existing : participants) {
            if (existing.getName().equals(participant.getName())) {
                throw new IllegalStateException("Ya hay un participante de eliminación llamado '"
                        + participant.getName() + "'.");
            }
        }
        participants.add(participant);
    }

    /** Participantes en orden de registro (copia de solo lectura). */
    public List<CityDataParticipant> participants() {
        return List.copyOf(participants);
    }
}
