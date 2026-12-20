package com.mineglicht.citycore.core.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ServiceRegistryTest {

    // Interfaz y clase de ejemplo, como serían CityService y CityServiceImpl.
    interface GreetingService {
        String greet();
    }

    static class GreetingServiceImpl implements GreetingService {
        @Override
        public String greet() {
            return "hola";
        }
    }

    private ServiceRegistry registry;

    @BeforeEach
    void setUp() {
        registry = new ServiceRegistry();
    }

    @Test
    void devuelveElServicioRegistrado() {
        GreetingServiceImpl impl = new GreetingServiceImpl();
        registry.register(GreetingService.class, impl);

        assertSame(impl, registry.get(GreetingService.class));
        assertSame(impl, registry.find(GreetingService.class).orElseThrow());
    }

    @Test
    void servicioQueFaltaDaErrorClaro() {
        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> registry.get(GreetingService.class));

        assertEquals("No hay ningún servicio registrado para GreetingService.", e.getMessage());
    }

    @Test
    void findDevuelveVacioSiNoExiste() {
        assertTrue(registry.find(GreetingService.class).isEmpty());
    }

    @Test
    void noSePuedeRegistrarDosVeces() {
        registry.register(GreetingService.class, new GreetingServiceImpl());

        assertThrows(IllegalStateException.class,
                () -> registry.register(GreetingService.class, new GreetingServiceImpl()));
    }

    @Test
    void noAceptaNull() {
        assertThrows(IllegalArgumentException.class, () -> registry.register(GreetingService.class, null));
        assertThrows(IllegalArgumentException.class,
                () -> registry.register(null, new GreetingServiceImpl()));
    }

    @Test
    void clearVaciaElRegistro() {
        registry.register(GreetingService.class, new GreetingServiceImpl());

        registry.clear();

        assertTrue(registry.find(GreetingService.class).isEmpty());
    }
}
