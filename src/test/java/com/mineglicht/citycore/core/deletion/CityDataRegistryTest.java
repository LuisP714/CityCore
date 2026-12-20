package com.mineglicht.citycore.core.deletion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import org.junit.jupiter.api.Test;

class CityDataRegistryTest {

    /** Participante mínimo: datos en memoria, responde al momento. */
    record FakeParticipant(String getName) implements CityDataParticipant {
        @Override
        public CompletableFuture<Void> deleteCityData(UUID cityId) {
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public CompletableFuture<Boolean> verify(UUID cityId) {
            return CompletableFuture.completedFuture(true);
        }
    }

    @Test
    void mantieneElOrdenDeRegistro() {
        CityDataRegistry registry = new CityDataRegistry();
        registry.register(new FakeParticipant("citizenship"));
        registry.register(new FakeParticipant("jp"));
        registry.register(new FakeParticipant("residence"));

        assertEquals(List.of("citizenship", "jp", "residence"),
                registry.participants().stream().map(CityDataParticipant::getName).toList());
    }

    @Test
    void nombreRepetidoSeRechaza() {
        CityDataRegistry registry = new CityDataRegistry();
        registry.register(new FakeParticipant("jp"));

        assertThrows(IllegalStateException.class, () -> registry.register(new FakeParticipant("jp")));
    }

    @Test
    void sinNombreSeRechaza() {
        CityDataRegistry registry = new CityDataRegistry();

        assertThrows(IllegalArgumentException.class, () -> registry.register(new FakeParticipant(" ")));
        assertThrows(IllegalArgumentException.class, () -> registry.register(null));
    }

    @Test
    void laListaNoSePuedeModificarDesdeFuera() {
        CityDataRegistry registry = new CityDataRegistry();
        registry.register(new FakeParticipant("jp"));

        assertThrows(UnsupportedOperationException.class,
                () -> registry.participants().add(new FakeParticipant("otro")));
    }
}
