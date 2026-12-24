package com.mineglicht.citycore.security.internal;

import java.util.Optional;

import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;

import com.mineglicht.citycore.cities.api.City;
import com.mineglicht.citycore.cities.api.CityService;
import com.mineglicht.citycore.cities.api.CityState;
import com.mineglicht.citycore.cities.territory.api.TerritoryService;
import com.mineglicht.citycore.core.message.MessageService;

/**
 * PvP bloqueado dentro de una ciudad En recuperación (paso 5.5, R13).
 *
 * Se cancela el daño entre jugadores (golpe, flecha, poción...) si la víctima o el
 * atacante están dentro del territorio de una ciudad En recuperación: así nadie
 * dispara desde fuera a quien está dentro, ni al revés. Fuera de la recuperación no
 * se toca el PvP (siguen las reglas del servidor, de WorldGuard y de Residence).
 */
public class PvpBlockListener implements Listener {

    private final CityService cities;
    private final TerritoryService territories;
    private final MessageService messages;

    public PvpBlockListener(CityService cities, TerritoryService territories, MessageService messages) {
        this.cities = cities;
        this.territories = territories;
        this.messages = messages;
    }

    /** Las reglas, sin servidor (para las pruebas): el estado de la ciudad donde está cada uno, si está en una. */
    public static boolean blocks(Optional<CityState> victimCity, Optional<CityState> attackerCity) {
        return victimCity.filter(CityState.RECOVERING::equals).isPresent()
                || attackerCity.filter(CityState.RECOVERING::equals).isPresent();
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player victim)
                || !(event.getDamageSource().getCausingEntity() instanceof Player attacker)
                || attacker.equals(victim)) { // hacerse daño a uno mismo (su TNT, su flecha) no es PvP
            return;
        }
        Optional<City> victimCity = cityAt(victim.getLocation());
        Optional<City> attackerCity = cityAt(attacker.getLocation());
        if (!blocks(victimCity.map(City::state), attackerCity.map(City::state))) {
            return;
        }
        event.setCancelled(true);
        City recovering = victimCity.filter(city -> city.state() == CityState.RECOVERING).orElseGet(attackerCity::get);
        messages.actionBar(attacker, "pvp.recovering", "city", recovering.name());
    }

    private Optional<City> cityAt(Location location) {
        return territories.getCityAt(location.getWorld().getName(), location.getBlockX(), location.getBlockZ())
                .flatMap(cities::getCity);
    }
}
