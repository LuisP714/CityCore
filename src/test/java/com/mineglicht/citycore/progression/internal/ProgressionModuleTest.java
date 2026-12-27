package com.mineglicht.citycore.progression.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import java.util.UUID;
import java.util.logging.Logger;

import org.junit.jupiter.api.Test;

import com.mineglicht.citycore.core.service.ServiceRegistry;
import com.mineglicht.citycore.progression.api.CityLevelService;
import com.mineglicht.citycore.progression.api.events.CityLevelChanged;

class ProgressionModuleTest {

    @Test
    void registraElServicioRealEnOnLoad() {
        ServiceRegistry services = new ServiceRegistry();

        new ProgressionModule(services, Logger.getLogger("ProgressionModuleTest"), null).onLoad();

        assertInstanceOf(CityLevelServiceImpl.class, services.get(CityLevelService.class));
    }

    @Test
    void lasCiudadesEmpiezanEnNivelUno() {
        CityLevelService levels = new CityLevelServiceImpl(new LevelRepository(), LevelRequirementsTest.requirements(LevelRequirementsTest.LEVELS, 14));

        assertEquals(1, levels.getLevel(UUID.randomUUID()));
    }

    @Test
    void elEventoGuardaLosNiveles() {
        UUID city = UUID.randomUUID();
        CityLevelChanged event = new CityLevelChanged(city, 1, 2);

        assertEquals(city, event.getCityId());
        assertEquals(1, event.getOldLevel());
        assertEquals(2, event.getNewLevel());
    }
}
