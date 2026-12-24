package com.mineglicht.citycore.integration.residence;

import java.util.Optional;
import java.util.UUID;

import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

import com.bekvon.bukkit.residence.event.ResidenceAreaAddEvent;
import com.bekvon.bukkit.residence.event.ResidenceCreationEvent;
import com.bekvon.bukkit.residence.event.ResidenceRentEvent;
import com.bekvon.bukkit.residence.event.ResidenceSizeChangeEvent;
import com.bekvon.bukkit.residence.protection.ClaimedResidence;
import com.bekvon.bukkit.residence.protection.CuboidArea;
import com.mineglicht.citycore.cities.api.City;
import com.mineglicht.citycore.cities.api.CityService;
import com.mineglicht.citycore.core.message.MessageService;
import com.mineglicht.citycore.integration.region.RegionBounds;

/**
 * Dónde pueden los jugadores tener regiones de Residence:
 * - Solo dentro de una ciudad, enteras (nada fuera ni a medias en el borde).
 * - Solo en su propia ciudad: hay que ser ciudadano de la ciudad donde se crea.
 * - Alquilar una subzona o región: también solo los ciudadanos de esa ciudad (por ahora).
 *
 * Se comprueba al crear una región, al ampliarla o cambiarla de tamaño y al añadirle un área.
 * Las subzonas no se comprueban: van siempre dentro de su región, que ya está dentro de la ciudad.
 * Los administradores (permiso citycore.admin.residence, modo admin de Residence o la consola)
 * no tienen estas restricciones.
 */
public class ResidenceClaimListener implements Listener {

    public static final String BYPASS_PERMISSION = "citycore.admin.residence";

    /** Resultado de comprobar dónde quiere un jugador una región. */
    enum Verdict { ALLOWED, OUTSIDE_CITY, NOT_CITIZEN }

    /** Qué ciudad hay en un bloque (TerritoryService::getCityAt). */
    @FunctionalInterface
    interface CityAt {
        Optional<UUID> at(String world, int x, int z);
    }

    private final CityAt cityAt;
    private final CityService cities;
    private final MessageService messages;

    public ResidenceClaimListener(CityAt cityAt, CityService cities, MessageService messages) {
        this.cityAt = cityAt;
        this.cities = cities;
        this.messages = messages;
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onCreate(ResidenceCreationEvent event) {
        check(event, event.getPlayer(), event.isAdmin(), event.getPhysicalArea());
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onAreaAdd(ResidenceAreaAddEvent event) {
        if (!isSubzone(event.getResidence())) {
            check(event, event.getPlayer(), event.isAdmin(), event.getPhysicalArea());
        }
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onResize(ResidenceSizeChangeEvent event) {
        if (!isSubzone(event.getResidence())) {
            check(event, event.getPlayer(), event.isAdmin(), event.getNewArea());
        }
    }

    /** Solo los ciudadanos de la ciudad pueden alquilar dentro de ella (por ahora). */
    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onRent(ResidenceRentEvent event) {
        Player player = event.getPlayer();
        if (event.getCause() != ResidenceRentEvent.RentEventType.RENT || exempt(player, event.isAdmin())
                || event.getResidence() == null) {
            return;
        }
        CuboidArea area = event.getResidence().getMainArea();
        if (area == null) {
            return;
        }
        Optional<UUID> city = cityContaining(CityResidencesImpl.bounds(area), cityAt);
        if (city.isPresent() && !city.equals(playerCity(player))) {
            event.setCancelled(true);
            messages.send(player, "residence.rent-not-citizen", "city", cityName(city.get()));
        }
    }

    private void check(Cancellable event, Player player, boolean admin, CuboidArea area) {
        if (exempt(player, admin) || area == null) {
            return;
        }
        RegionBounds bounds = CityResidencesImpl.bounds(area);
        switch (judge(bounds, cityAt, playerCity(player))) {
            case ALLOWED -> { }
            case OUTSIDE_CITY -> {
                event.setCancelled(true);
                messages.send(player, "residence.outside-city");
            }
            case NOT_CITIZEN -> {
                event.setCancelled(true);
                messages.send(player, "residence.not-citizen",
                        "city", cityContaining(bounds, cityAt).map(this::cityName).orElse(""));
            }
        }
    }

    /**
     * La regla, sin Bukkit (para las pruebas): la región debe quedar entera dentro de una ciudad,
     * y esa ciudad debe ser la del jugador.
     */
    static Verdict judge(RegionBounds area, CityAt cityAt, Optional<UUID> playerCity) {
        Optional<UUID> city = cityContaining(area, cityAt);
        if (city.isEmpty()) {
            return Verdict.OUTSIDE_CITY;
        }
        return city.equals(playerCity) ? Verdict.ALLOWED : Verdict.NOT_CITIZEN;
    }

    /**
     * La ciudad que contiene el rectángulo entero, o vacío. Los territorios son rectángulos y no
     * se solapan, así que basta con mirar las cuatro esquinas: si las cuatro están en la misma
     * ciudad, todo el rectángulo está dentro de ella.
     */
    static Optional<UUID> cityContaining(RegionBounds area, CityAt cityAt) {
        Optional<UUID> city = cityAt.at(area.world(), area.minX(), area.minZ());
        if (city.isEmpty()
                || !city.equals(cityAt.at(area.world(), area.maxX(), area.minZ()))
                || !city.equals(cityAt.at(area.world(), area.minX(), area.maxZ()))
                || !city.equals(cityAt.at(area.world(), area.maxX(), area.maxZ()))) {
            return Optional.empty();
        }
        return city;
    }

    /** Sin jugador (la consola o un plugin), en modo admin de Residence o con el permiso: sin restricciones. */
    private static boolean exempt(Player player, boolean residenceAdmin) {
        return player == null || residenceAdmin || player.hasPermission(BYPASS_PERMISSION);
    }

    private static boolean isSubzone(ClaimedResidence res) {
        return res != null && res.isSubzone();
    }

    private Optional<UUID> playerCity(Player player) {
        return cities.getCityByPlayer(player.getUniqueId()).map(City::id);
    }

    private String cityName(UUID cityId) {
        return cities.getCity(cityId).map(City::name).orElse(cityId.toString());
    }
}
