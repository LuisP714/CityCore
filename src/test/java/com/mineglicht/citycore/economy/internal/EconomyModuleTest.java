package com.mineglicht.citycore.economy.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.logging.Logger;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.mineglicht.citycore.core.config.ReloadRegistry;
import com.mineglicht.citycore.core.service.ServiceRegistry;
import com.mineglicht.citycore.economy.api.EconomyCosts;
import com.mineglicht.citycore.economy.api.EconomyService;

class EconomyModuleTest {

    private static final Logger LOGGER = Logger.getLogger("EconomyModuleTest");

    @TempDir
    Path folder;

    private ServiceRegistry loadModule() {
        ServiceRegistry services = new ServiceRegistry();
        services.register(ReloadRegistry.class, new ReloadRegistry());
        new EconomyModule(services, LOGGER, null, folder,
                name -> EconomyModuleTest.class.getResourceAsStream("/" + name))
                .onLoad();
        return services;
    }

    @Test
    void registraLaEconomiaYLosCostesEnOnLoad() {
        ServiceRegistry services = loadModule();

        assertInstanceOf(CityFundService.class, services.get(EconomyService.class));
        assertInstanceOf(ConfigEconomyCosts.class, services.get(EconomyCosts.class));
        assertTrue(Files.exists(folder.resolve("economy.yml")), "Copia economy.yml del .jar");
    }

    @Test
    void ccReloadReleeEconomyYml() throws IOException {
        ServiceRegistry services = loadModule();
        ReloadRegistry.Entry entry = services.get(ReloadRegistry.class).entries().getFirst();
        assertEquals("economy.yml", entry.fileName());

        Path file = folder.resolve("economy.yml");
        Files.writeString(file, Files.readString(file).replace("    1: 8", "    1: 9"));
        entry.reloader().reload();
        assertEquals(9, services.get(EconomyCosts.class).expansionPricePerBlock(1));

        Files.writeString(file, Files.readString(file).replace("    1: 9", "    1: -3"));
        assertThrows(IllegalStateException.class, entry.reloader()::reload);
        assertEquals(9, services.get(EconomyCosts.class).expansionPricePerBlock(1), "Se mantiene el anterior");
    }

}
