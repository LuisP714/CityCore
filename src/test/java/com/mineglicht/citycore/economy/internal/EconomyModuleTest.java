package com.mineglicht.citycore.economy.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.UUID;
import java.util.logging.Logger;

import org.junit.jupiter.api.Test;

import com.mineglicht.citycore.core.service.ServiceRegistry;
import com.mineglicht.citycore.economy.api.ChargeResult;
import com.mineglicht.citycore.economy.api.EconomyService;

class EconomyModuleTest {

    private static final Logger LOGGER = Logger.getLogger("EconomyModuleTest");
    private static final UUID CITY = UUID.randomUUID();

    @Test
    void registraElStubEnOnLoad() {
        ServiceRegistry services = new ServiceRegistry();

        new EconomyModule(services, LOGGER).onLoad();

        assertInstanceOf(StubEconomyService.class, services.get(EconomyService.class));
    }

    @Test
    void elStubAceptaTodoCobro() {
        EconomyService economy = new StubEconomyService(LOGGER);

        assertEquals(ChargeResult.OK, economy.charge(CITY, 80_000, "prueba"));
        assertEquals(0, economy.getBalance(CITY));
        economy.refund(CITY, 80_000); // solo se anota en la consola
    }

    @Test
    void cantidadNegativaSeRechaza() {
        EconomyService economy = new StubEconomyService(LOGGER);

        assertThrows(IllegalArgumentException.class, () -> economy.charge(CITY, -1, "prueba"));
        assertThrows(IllegalArgumentException.class, () -> economy.refund(CITY, -1));
    }
}
