package com.mineglicht.citycore.integration.residence;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;

import org.junit.jupiter.api.Test;

/** El resto del adaptador necesita un servidor con Residence: se prueba en el servidor de pruebas. */
class ResidenceAdapterImplTest {

    @Test
    void nombreDeRegionValidoParaResidence() {
        UUID id = UUID.fromString("3f2a8c1e-0000-4000-8000-000000000001");
        String name = ResidenceAdapterImpl.regionName(id);
        assertEquals("citycore-3f2a8c1e-0000-4000-8000-000000000001", name);
        // Residence rechaza nombres con ':', '.' o '|' y, por defecto, todo lo que no sea letras, números, '-' o '_'.
        assertTrue(name.matches("[a-zA-Z0-9_-]+"), name);
        assertFalse(name.contains(":") || name.contains(".") || name.contains("|"));
    }
}
