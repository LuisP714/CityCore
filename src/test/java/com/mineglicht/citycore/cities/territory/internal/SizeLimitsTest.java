package com.mineglicht.citycore.cities.territory.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

class SizeLimitsTest {

    private static YamlConfiguration table(String yaml) throws Exception {
        YamlConfiguration config = new YamlConfiguration();
        config.loadFromString(yaml);
        return config;
    }

    @Test
    void tamañoPorNivel() throws Exception {
        SizeLimits limits = new SizeLimits(() -> {
            try {
                return table("1: {width: 100, length: 100}\n3: {width: 200, length: 150}\n");
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });

        assertEquals(new SizeLimits.Size(100, 100), limits.maxFor(1));
        assertEquals(new SizeLimits.Size(100, 100), limits.maxFor(2), "Sin fila: el nivel definido más alto por debajo");
        assertEquals(new SizeLimits.Size(200, 150), limits.maxFor(3));
        assertEquals(new SizeLimits.Size(200, 150), limits.maxFor(10));
    }

    @Test
    void erroresDeConfiguracionClaros() throws Exception {
        YamlConfiguration sinNivel1 = table("2: {width: 100, length: 100}\n");
        YamlConfiguration sinLargo = table("1: {width: 100}\n");
        YamlConfiguration claveRara = table("uno: {width: 100, length: 100}\n");

        assertThrows(IllegalStateException.class, () -> new SizeLimits(() -> sinNivel1).maxFor(1));
        assertThrows(IllegalStateException.class, () -> new SizeLimits(() -> sinLargo).maxFor(1));
        assertThrows(IllegalStateException.class, () -> new SizeLimits(() -> claveRara).maxFor(1));
    }
}
