package com.mineglicht.citycore.core.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

class ReloadRegistryTest {

    @Test
    void guardaLosArchivosEnOrden() {
        ReloadRegistry registry = new ReloadRegistry();
        List<String> reloaded = new ArrayList<>();
        registry.register("messages.yml", () -> reloaded.add("messages"));
        registry.register("config.yml", () -> reloaded.add("config"));
        registry.register("economy.yml", () -> reloaded.add("economy"));

        assertEquals(List.of("messages.yml", "config.yml", "economy.yml"),
                registry.entries().stream().map(ReloadRegistry.Entry::fileName).toList());
        registry.entries().forEach(entry -> entry.reloader().reload());
        assertEquals(List.of("messages", "config", "economy"), reloaded);
    }

    @Test
    void noSePuedeApuntarDosVecesElMismoArchivo() {
        ReloadRegistry registry = new ReloadRegistry();
        registry.register("economy.yml", () -> { });
        assertThrows(IllegalStateException.class, () -> registry.register("economy.yml", () -> { }));
    }
}
