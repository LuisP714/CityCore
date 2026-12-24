package com.mineglicht.citycore.integration.region;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;
import java.util.UUID;
import java.util.logging.Logger;

import org.bukkit.Server;
import org.bukkit.plugin.PluginManager;
import org.junit.jupiter.api.Test;

import com.mineglicht.citycore.core.service.ServiceRegistry;

class PendingRegionAdapterTest {

    private static final Logger LOGGER = Logger.getLogger("PendingRegionAdapterTest");
    private static final UUID CITY = UUID.randomUUID();
    private static final RegionBounds SMALL = new RegionBounds("world", -25, 24, -25, 24);
    private static final RegionBounds BIG = new RegionBounds("world", -25, 34, -25, 24);

    @Test
    void cicloDeVidaDeUnaRegion() {
        CityRegionAdapter regions = new PendingRegionAdapter(LOGGER);

        assertTrue(regions.createRegion(CITY, SMALL));
        assertTrue(regions.hasRegion(CITY));
        assertTrue(regions.resizeRegion(CITY, BIG));
        assertTrue(regions.setProtection(CITY, false));
        assertTrue(regions.deleteRegion(CITY));
        assertFalse(regions.hasRegion(CITY));
    }

    @Test
    void operacionesSinRegionFallan() {
        CityRegionAdapter regions = new PendingRegionAdapter(LOGGER);

        assertFalse(regions.resizeRegion(CITY, BIG));
        assertFalse(regions.setProtection(CITY, true));
        assertTrue(regions.deleteRegion(CITY), "Borrar lo que no existe deja el mismo resultado");
    }

    @Test
    void noSeCreanDosRegionesParaLaMismaCiudad() {
        CityRegionAdapter regions = new PendingRegionAdapter(LOGGER);
        regions.createRegion(CITY, SMALL);

        assertFalse(regions.createRegion(CITY, BIG));
    }

    @Test
    void limitesNoValidosSeRechazan() {
        assertThrows(IllegalArgumentException.class, () -> new RegionBounds("world", 10, 0, 0, 10));
        assertThrows(IllegalArgumentException.class, () -> new RegionBounds(" ", 0, 10, 0, 10));
    }

    @Test
    void sinWorldGuardInstaladoElModuloRegistraElDeRespaldoEnOnLoad() {
        ServiceRegistry services = new ServiceRegistry();

        new RegionModule(services, LOGGER, serverWithoutPlugins()).onLoad();

        assertInstanceOf(PendingRegionAdapter.class, services.get(CityRegionAdapter.class));
    }

    /** Servidor falso: solo responde que no hay ningún plugin instalado (tampoco WorldGuard). */
    private static Server serverWithoutPlugins() {
        PluginManager plugins = (PluginManager) Proxy.newProxyInstance(PluginManager.class.getClassLoader(),
                new Class<?>[] {PluginManager.class}, (proxy, method, args) -> {
                    if (method.getName().equals("getPlugin")) {
                        return null;
                    }
                    throw new UnsupportedOperationException(method.getName());
                });
        return (Server) Proxy.newProxyInstance(Server.class.getClassLoader(), new Class<?>[] {Server.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("getPluginManager")) {
                        return plugins;
                    }
                    throw new UnsupportedOperationException(method.getName());
                });
    }

    @Test
    void miembrosDeLaRegion() {
        PendingRegionAdapter regions = new PendingRegionAdapter(LOGGER);
        UUID player = UUID.randomUUID();
        regions.createRegion(CITY, SMALL);

        assertTrue(regions.addMember(CITY, player));
        assertTrue(regions.isMember(CITY, player));
        assertTrue(regions.removeMember(CITY, player));
        assertFalse(regions.isMember(CITY, player));
    }

    @Test
    void sinRegionNoSeAnadenMiembrosPeroQuitarCuentaComoHecho() {
        PendingRegionAdapter regions = new PendingRegionAdapter(LOGGER);
        UUID player = UUID.randomUUID();

        assertFalse(regions.addMember(CITY, player));
        assertTrue(regions.removeMember(CITY, player), "Quitar lo que no existe deja el mismo resultado");
    }

    @Test
    void alBorrarLaRegionSeVanSusMiembros() {
        PendingRegionAdapter regions = new PendingRegionAdapter(LOGGER);
        UUID player = UUID.randomUUID();
        regions.createRegion(CITY, SMALL);
        regions.addMember(CITY, player);

        regions.deleteRegion(CITY);
        regions.createRegion(CITY, SMALL);
        assertFalse(regions.isMember(CITY, player), "Una región nueva empieza sin miembros");
    }

    @Test
    void elParticipanteBorraLaRegionAlEliminarLaCiudad() {
        CityRegionAdapter regions = new PendingRegionAdapter(LOGGER);
        regions.createRegion(CITY, SMALL);
        RegionDataParticipant participant = new RegionDataParticipant(regions);

        assertFalse(participant.verify(CITY).join(), "Aún tiene región");
        participant.deleteCityData(CITY).join();
        assertTrue(participant.verify(CITY).join());
    }

    @Test
    void unRectanguloContieneAOtroSoloSiQuedaEnteroDentro() {
        RegionBounds city = new RegionBounds("world", 0, 99, 0, 99);

        assertTrue(city.contains(new RegionBounds("world", 0, 99, 0, 99)), "Los bordes cuentan como dentro");
        assertTrue(city.contains(new RegionBounds("world", 10, 20, 10, 20)));
        assertFalse(city.contains(new RegionBounds("world", 90, 100, 10, 20)), "A medias en el borde");
        assertFalse(city.contains(new RegionBounds("world_nether", 10, 20, 10, 20)), "Otro mundo");
    }

    @Test
    void dosRectangulosSeTocanSiCompartenAlMenosUnBloque() {
        RegionBounds city = new RegionBounds("world", 0, 99, 0, 99);

        assertTrue(city.intersects(new RegionBounds("world", 99, 120, 50, 60)), "Comparten la columna x = 99");
        assertFalse(city.intersects(new RegionBounds("world", 100, 120, 50, 60)));
        assertFalse(city.intersects(new RegionBounds("world_nether", 0, 99, 0, 99)));
    }
}
