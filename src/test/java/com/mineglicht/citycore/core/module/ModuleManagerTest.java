package com.mineglicht.citycore.core.module;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.logging.Logger;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ModuleManagerTest {

    // Cada módulo falso anota aquí lo que le pasa, por ejemplo "enable:core".
    private List<String> events;
    private ModuleManager manager;

    @BeforeEach
    void setUp() {
        events = new ArrayList<>();
        manager = new ModuleManager(Logger.getLogger("ModuleManagerTest"));
    }

    @Test
    void cargaPorDependenciasAunqueSeRegistrenDesordenados() {
        manager.registerModule(new FakeModule("cities", "core", "economy"));
        manager.registerModule(new FakeModule("economy", "core"));
        manager.registerModule(new FakeModule("core"));

        manager.enableModules();

        assertEquals(List.of(
                "load:core", "load:economy", "load:cities",
                "enable:core", "enable:economy", "enable:cities"), events);
    }

    @Test
    void apagaEnOrdenInverso() {
        manager.registerModule(new FakeModule("core"));
        manager.registerModule(new FakeModule("cities", "core"));
        manager.enableModules();
        events.clear();

        manager.disableModules();

        assertEquals(List.of("disable:cities", "disable:core"), events);
    }

    @Test
    void dependenciaFaltanteDaErrorClaroSinIniciarNada() {
        manager.registerModule(new FakeModule("core"));
        manager.registerModule(new FakeModule("cities", "core", "economy"));

        IllegalStateException e = assertThrows(IllegalStateException.class, manager::enableModules);

        assertEquals("El módulo 'cities' depende de 'economy', pero 'economy' no está registrado.",
                e.getMessage());
        assertTrue(events.isEmpty(), "Ningún módulo debe haberse cargado");
    }

    @Test
    void cicloDaErrorConElCamino() {
        manager.registerModule(new FakeModule("a", "b"));
        manager.registerModule(new FakeModule("b", "c"));
        manager.registerModule(new FakeModule("c", "a"));

        IllegalStateException e = assertThrows(IllegalStateException.class, manager::enableModules);

        assertEquals("Dependencia circular entre módulos: a -> b -> c -> a", e.getMessage());
        assertTrue(events.isEmpty());
    }

    @Test
    void moduloQueDependeDeSiMismoEsUnCiclo() {
        manager.registerModule(new FakeModule("a", "a"));

        IllegalStateException e = assertThrows(IllegalStateException.class, manager::enableModules);

        assertEquals("Dependencia circular entre módulos: a -> a", e.getMessage());
    }

    @Test
    void idDuplicadoSeRechaza() {
        manager.registerModule(new FakeModule("core"));

        assertThrows(IllegalStateException.class, () -> manager.registerModule(new FakeModule("core")));
    }

    @Test
    void idVacioSeRechaza() {
        assertThrows(IllegalArgumentException.class, () -> manager.registerModule(new FakeModule(" ")));
    }

    @Test
    void siUnModuloFallaSeApaganSoloLosYaActivados() {
        manager.registerModule(new FakeModule("core"));
        FakeModule broken = new FakeModule("cities", "core");
        broken.failOnEnable = true;
        manager.registerModule(broken);
        manager.registerModule(new FakeModule("security", "cities"));

        IllegalStateException e = assertThrows(IllegalStateException.class, manager::enableModules);

        assertEquals("El módulo 'cities' falló al activarse (onEnable).", e.getMessage());
        assertEquals(List.of(
                "load:core", "load:cities", "load:security",
                "enable:core", "enable:cities", "disable:core"), events);

        // Llamar a disableModules otra vez (como hace onDisable del plugin) no repite nada.
        events.clear();
        manager.disableModules();
        assertTrue(events.isEmpty());
    }

    /** Módulo de mentira que solo anota sus llamadas en "events". */
    private class FakeModule implements CityModule {
        private final String id;
        private final Set<String> dependencies;
        boolean failOnEnable;

        FakeModule(String id, String... dependencies) {
            this.id = id;
            this.dependencies = Set.of(dependencies);
        }

        @Override
        public String getId() {
            return id;
        }

        @Override
        public Set<String> getDependencies() {
            return dependencies;
        }

        @Override
        public void onLoad() {
            events.add("load:" + id);
        }

        @Override
        public void onEnable() {
            events.add("enable:" + id);
            if (failOnEnable) {
                throw new RuntimeException("fallo simulado");
            }
        }

        @Override
        public void onDisable() {
            events.add("disable:" + id);
        }
    }
}
