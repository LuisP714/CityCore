package com.mineglicht.citycore.integration.residence;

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

class PendingResidenceAdapterTest {

    private static final Logger LOGGER = Logger.getLogger("PendingResidenceAdapterTest");
    private static final UUID CITY = UUID.randomUUID();
    private static final RegionBounds SMALL = new RegionBounds("world", -25, 24, -25, 24);
    private static final RegionBounds BIG = new RegionBounds("world", -25, 34, -25, 24);

    @Test
    void cicloDeVidaDeUnaRegion() {
        ResidenceAdapter residence = new PendingResidenceAdapter(LOGGER);

        assertTrue(residence.createRegion(CITY, SMALL));
        assertTrue(residence.hasRegion(CITY));
        assertTrue(residence.resizeRegion(CITY, BIG));
        assertTrue(residence.setProtection(CITY, false));
        assertTrue(residence.deleteRegion(CITY));
        assertFalse(residence.hasRegion(CITY));
    }

    @Test
    void operacionesSinRegionFallan() {
        ResidenceAdapter residence = new PendingResidenceAdapter(LOGGER);

        assertFalse(residence.resizeRegion(CITY, BIG));
        assertFalse(residence.setProtection(CITY, true));
        assertTrue(residence.deleteRegion(CITY), "Borrar lo que no existe deja el mismo resultado");
    }

    @Test
    void noSeCreanDosRegionesParaLaMismaCiudad() {
        ResidenceAdapter residence = new PendingResidenceAdapter(LOGGER);
        residence.createRegion(CITY, SMALL);

        assertFalse(residence.createRegion(CITY, BIG));
    }

    @Test
    void limitesNoValidosSeRechazan() {
        assertThrows(IllegalArgumentException.class, () -> new RegionBounds("world", 10, 0, 0, 10));
        assertThrows(IllegalArgumentException.class, () -> new RegionBounds(" ", 0, 10, 0, 10));
    }

    @Test
    void sinResidenceInstaladoElModuloRegistraElProvisionalEnOnLoad() {
        ServiceRegistry services = new ServiceRegistry();

        new ResidenceModule(services, LOGGER, serverWithoutResidence()).onLoad();

        assertInstanceOf(PendingResidenceAdapter.class, services.get(ResidenceAdapter.class));
    }

    /** Servidor falso: solo responde que no hay ningún plugin llamado Residence. */
    private static Server serverWithoutResidence() {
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
        PendingResidenceAdapter residence = new PendingResidenceAdapter(LOGGER);
        UUID player = UUID.randomUUID();
        residence.createRegion(CITY, SMALL);

        assertTrue(residence.addMember(CITY, player));
        assertTrue(residence.isMember(CITY, player));
        assertTrue(residence.removeMember(CITY, player));
        assertFalse(residence.isMember(CITY, player));
    }

    @Test
    void sinRegionNoSeAnadenMiembrosPeroQuitarCuentaComoHecho() {
        PendingResidenceAdapter residence = new PendingResidenceAdapter(LOGGER);
        UUID player = UUID.randomUUID();

        assertFalse(residence.addMember(CITY, player));
        assertTrue(residence.removeMember(CITY, player), "Quitar lo que no existe deja el mismo resultado");
    }

    @Test
    void alBorrarLaRegionSeVanSusMiembros() {
        PendingResidenceAdapter residence = new PendingResidenceAdapter(LOGGER);
        UUID player = UUID.randomUUID();
        residence.createRegion(CITY, SMALL);
        residence.addMember(CITY, player);

        residence.deleteRegion(CITY);
        residence.createRegion(CITY, SMALL);
        assertFalse(residence.isMember(CITY, player), "Una región nueva empieza sin miembros");
    }

    @Test
    void elParticipanteBorraLaRegionAlEliminarLaCiudad() {
        ResidenceAdapter residence = new PendingResidenceAdapter(LOGGER);
        residence.createRegion(CITY, SMALL);
        ResidenceDataParticipant participant = new ResidenceDataParticipant(residence);

        assertFalse(participant.verify(CITY).join(), "Aún tiene región");
        participant.deleteCityData(CITY).join();
        assertTrue(participant.verify(CITY).join());
    }
}
