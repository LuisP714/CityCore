package com.mineglicht.citycore.cities.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class CityNamesTest {

    @Test
    void clavesDeLasCiudadesIniciales() {
        assertEquals("vandellos", CityNames.toKey("Vandellos"));
        assertEquals("lugo", CityNames.toKey("LUGO"));
        assertEquals("la-rinconada", CityNames.toKey("La Rinconada"));
        assertEquals("fresno", CityNames.toKey("Fresno"));
    }

    @Test
    void laClaveQuitaTildesYUneEspacios() {
        assertEquals("pena-de-aguila", CityNames.toKey("Peña  de  Águila"));
        assertEquals("san-jose", CityNames.toKey("San - José"));
    }

    @Test
    void limpiaEspaciosDelNombre() {
        assertEquals("La Rinconada", CityNames.cleanName("  La    Rinconada "));
    }

    @Test
    void nombresNoValidos() {
        assertThrows(CityException.class, () -> CityNames.cleanName(""));
        assertThrows(CityException.class, () -> CityNames.cleanName("   "));
        assertThrows(CityException.class, () -> CityNames.cleanName("Lugo!"));
        assertThrows(CityException.class, () -> CityNames.cleanName("-"));
        assertThrows(CityException.class, () -> CityNames.cleanName("a".repeat(CityNames.MAX_LENGTH + 1)));
    }

    @Test
    void especializacion() {
        assertEquals("Minera y portuaria", CityNames.cleanLabel(" Minera  y portuaria "));
        assertThrows(CityException.class, () -> CityNames.cleanLabel("x".repeat(CityNames.MAX_LENGTH + 1)));
        assertThrows(CityException.class, () -> CityNames.cleanLabel("ma\u0007l"));
    }
}
