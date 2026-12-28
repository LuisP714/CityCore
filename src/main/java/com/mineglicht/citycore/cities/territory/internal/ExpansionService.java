package com.mineglicht.citycore.cities.territory.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.IntToDoubleFunction;
import java.util.function.IntSupplier;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.bukkit.event.Event;

import com.mineglicht.citycore.cities.api.City;
import com.mineglicht.citycore.cities.api.CityService;
import com.mineglicht.citycore.cities.api.CityState;
import com.mineglicht.citycore.cities.internal.CityException;
import com.mineglicht.citycore.cities.territory.api.Direction;
import com.mineglicht.citycore.cities.territory.api.Territory;
import com.mineglicht.citycore.cities.territory.api.events.TerritoryExpanded;
import com.mineglicht.citycore.economy.api.ChargeResult;
import com.mineglicht.citycore.economy.api.EconomyService;
import com.mineglicht.citycore.integration.region.CityRegionAdapter;
import com.mineglicht.citycore.progression.api.CityLevelService;

/**
 * Expansión del territorio: validar → cobrar → ampliar la región de la ciudad →
 * guardar el territorio nuevo. Si la región falla, se devuelve el cobro y el
 * territorio no cambia.
 *
 * Una expansión a la vez por ciudad: todo el proceso ocurre seguido en el hilo
 * principal (economía y región responden al momento), así que dos expansiones
 * nunca se mezclan y no hace falta una cola. Si algún día el cobro pasara a ser
 * asíncrono, habría que añadirla.
 */
public class ExpansionService {

    /** Resultado de una expansión hecha. */
    public record Result(City city, Direction direction, int blocks, long cost, Territory before, Territory after) {
    }

    private final CityService cities;
    private final TerritoryServiceImpl territories;
    private final CityLevelService levels;
    private final EconomyService economy;
    private final CityRegionAdapter regions;
    private final IntSupplier maxPerCommand;
    private final IntToDoubleFunction pricePerBlock;
    private final Consumer<Event> events;
    private final Logger logger;

    /**
     * @param maxPerCommand expansion.max-per-command de config.yml, leído en cada uso
     * @param pricePerBlock precio por bloque según el nivel de la ciudad (EconomyCosts, economy.yml)
     */
    public ExpansionService(CityService cities, TerritoryServiceImpl territories, CityLevelService levels,
                            EconomyService economy, CityRegionAdapter regions, IntSupplier maxPerCommand,
                            IntToDoubleFunction pricePerBlock, Consumer<Event> events, Logger logger) {
        this.cities = cities;
        this.territories = territories;
        this.levels = levels;
        this.economy = economy;
        this.regions = regions;
        this.maxPerCommand = maxPerCommand;
        this.pricePerBlock = pricePerBlock;
        this.events = events;
        this.logger = logger;
    }

    /**
     * Avanza blocks bloques el lado del territorio que mira hacia direction.
     * Lanza CityException (con el mensaje para el jugador) si no se puede.
     */
    public Result expand(UUID cityId, Direction direction, int blocks) {
        City city = cities.getCity(cityId).orElseThrow(() -> new CityException("city.not-found"));
        if (city.pendingDeletion()) {
            throw new CityException("city.being-deleted", "city", city.name());
        }
        if (city.state() != CityState.ACTIVE) {
            // El estado va como CityState: el comando lo traduce con state.* de messages.yml.
            throw new CityException("expand.not-active", "city", city.name(), "state", city.state());
        }
        Territory before = territories.getTerritory(cityId).orElseThrow(() ->
                new CityException("city.no-territory", "city", city.name()));

        // 1. Cantidad de bloques.
        int max = maxPerCommand.getAsInt();
        if (blocks < 1 || blocks > max) {
            throw new CityException("expand.amount", "max", max);
        }
        // 2 y 3. Tamaño máximo del nivel y choque con otros territorios.
        Territory after = before.expand(direction, blocks);
        int level = levels.getLevel(cityId);
        territories.validate(cityId, after, level, this::nameOf);

        // 4. Cobro al fondo colectivo.
        long cost = cost(blocks, before.sideLength(direction), level);
        String reason = "expansión de " + city.name() + ": " + blocks + " bloques al " + direction.getDisplayName();
        charge(cityId, cost, reason);

        // 5. Región de la ciudad (WorldGuard). Si falla, se devuelve el cobro y el territorio queda como estaba.
        if (!resizeRegion(cityId, after)) {
            refund(cityId, cost, city.name());
            throw new CityException("expand.region-failed");
        }
        territories.put(cityId, after);
        events.accept(new TerritoryExpanded(cityId, before, after, direction, blocks));
        return new Result(city, direction, blocks, cost, before, after);
    }

    /**
     * Coste = bloques nuevos de superficie × precio por bloque del nivel de la ciudad, redondeado
     * hacia arriba (la economía usa enteros y así nunca se cobra de menos).
     * Se usa BigDecimal porque con double 0.1 × 30 da 3.0000000000000004 y se
     * redondearía a 4.
     */
    long cost(int blocks, int sideLength, int cityLevel) {
        double price = pricePerBlock.applyAsDouble(cityLevel);
        long newBlocks = (long) blocks * sideLength;
        return BigDecimal.valueOf(price).multiply(BigDecimal.valueOf(newBlocks))
                .setScale(0, RoundingMode.CEILING).longValueExact();
    }

    private void charge(UUID cityId, long cost, String reason) {
        ChargeResult result;
        try {
            result = economy.charge(cityId, cost, reason);
        } catch (RuntimeException e) {
            logger.log(Level.WARNING, "Error al cobrar la " + reason, e);
            result = ChargeResult.ERROR;
        }
        switch (result) {
            case OK -> { }
            case INSUFFICIENT_FUNDS -> throw new CityException("expand.insufficient-funds", "cost", cost);
            case ERROR -> throw new CityException("expand.charge-error");
        }
    }

    private boolean resizeRegion(UUID cityId, Territory territory) {
        try {
            return regions.resizeRegion(cityId, TerritoryRegions.toBounds(territory));
        } catch (RuntimeException e) {
            logger.log(Level.WARNING, "Falló al ampliar la región de " + cityId, e);
            return false;
        }
    }

    private void refund(UUID cityId, long cost, String cityName) {
        try {
            economy.refund(cityId, cost);
        } catch (RuntimeException e) {
            // No debería pasar; queda en la consola para devolverlo a mano.
            logger.log(Level.SEVERE, "No se pudo devolver " + cost + " GLICHTCOINS a " + cityName
                    + " tras fallar la región. Devuélvelos a mano.", e);
        }
    }

    private String nameOf(UUID cityId) {
        return cities.getCity(cityId).map(City::name).orElse(cityId.toString());
    }
}
