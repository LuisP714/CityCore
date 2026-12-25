package com.mineglicht.citycore.cities.territory.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Logger;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.Event;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.mineglicht.citycore.cities.api.City;
import com.mineglicht.citycore.cities.api.CityLocation;
import com.mineglicht.citycore.cities.api.CityState;
import com.mineglicht.citycore.cities.api.StateChange;
import com.mineglicht.citycore.cities.internal.CapacityManager;
import com.mineglicht.citycore.cities.internal.CityException;
import com.mineglicht.citycore.cities.internal.CityRepository;
import com.mineglicht.citycore.cities.internal.CityServiceImpl;
import com.mineglicht.citycore.cities.territory.api.Direction;
import com.mineglicht.citycore.cities.territory.api.Territory;
import com.mineglicht.citycore.cities.territory.api.events.TerritoryExpanded;
import com.mineglicht.citycore.economy.api.ChargeResult;
import com.mineglicht.citycore.economy.api.EconomyService;
import com.mineglicht.citycore.integration.region.PendingRegionAdapter;
import com.mineglicht.citycore.integration.region.RegionBounds;

/** Sin base de datos: la expansión solo trabaja en memoria. */
class ExpansionServiceTest {

    private static final Logger LOGGER = Logger.getLogger("ExpansionServiceTest");
    /** Ciudad centrada en 0,0: territorio inicial 50×50, x -25..24, z -25..24. */
    private static final CityLocation CENTER = new CityLocation("world", 0, 64, 0, 0, 0);

    /** Economía falsa: devuelve result y anota cobros y devoluciones. */
    private static final class FakeEconomy implements EconomyService {
        ChargeResult result = ChargeResult.OK;
        final List<Long> charges = new ArrayList<>();
        final List<Long> refunds = new ArrayList<>();

        @Override
        public long getBalance(UUID cityId) {
            return 0;
        }

        @Override
        public ChargeResult charge(UUID cityId, long amount, String reason) {
            if (result == ChargeResult.OK) {
                charges.add(amount);
            }
            return result;
        }

        @Override
        public void refund(UUID cityId, long amount) {
            refunds.add(amount);
        }
    }

    private final FakeEconomy economy = new FakeEconomy();
    private final PendingRegionAdapter residence = new PendingRegionAdapter(LOGGER);
    private final List<Event> events = new ArrayList<>();
    private final YamlConfiguration sizeTable = new YamlConfiguration();
    private int maxPerCommand = 16;
    private double price = 8; // precio del nivel 1
    private int level = 1;   // nivel de la ciudad

    private TerritoryServiceImpl territories;
    private CityServiceImpl cities;
    private ExpansionService expansion;
    private City city;

    @BeforeEach
    void setUp() {
        sizeTable.set("1.width", 100);
        sizeTable.set("1.length", 100);
        territories = new TerritoryServiceImpl(new TerritoryRepository(), new SizeLimits(() -> sizeTable),
                () -> 0, () -> 50, () -> 50, this::cutsHouse);
        cities = new CityServiceImpl(new CityRepository(), new CapacityManager(() -> 20, Optional::empty),
                () -> 4, territories, residence, cityId -> 1, events::add, () -> Instant.EPOCH);
        expansion = new ExpansionService(cities, territories, cityId -> level, economy, residence,
                () -> maxPerCommand, lvl -> lvl == 1 ? price : 7, events::add, LOGGER);
        city = cities.createCity("Lugo", CENTER);
        events.clear();
    }

    /** Una casa de Residence de un jugador (null: ninguna), para la regla de no cortarla. */
    private RegionBounds house;

    /** Igual que CityResidences.findCut: la casa queda a medias (la toca sin contenerla). */
    private Optional<String> cutsHouse(RegionBounds territory) {
        return house != null && territory.intersects(house) && !territory.contains(house)
                ? Optional.of("casa") : Optional.empty();
    }

    private Territory territory() {
        return territories.getTerritory(city.id()).orElseThrow();
    }

    @Test
    void expandeCobraYAvisa() {
        ExpansionService.Result result = expansion.expand(city.id(), Direction.NORTH, 10);

        Territory expected = new Territory("world", -25, 24, -35, 24);
        assertEquals(expected, result.after());
        assertEquals(expected, territory());
        assertEquals(4000, result.cost(), "10 bloques × lado de 50 × 8");
        assertEquals(List.of(4000L), economy.charges);
        assertTrue(economy.refunds.isEmpty());
        TerritoryExpanded event = assertInstanceOf(TerritoryExpanded.class, events.getFirst());
        assertEquals(expected, event.getNewTerritory());
        assertEquals(Direction.NORTH, event.getDirection());
    }

    @Test
    void cantidadFueraDeRango() {
        assertThrows(CityException.class, () -> expansion.expand(city.id(), Direction.EAST, 0));
        assertThrows(CityException.class, () -> expansion.expand(city.id(), Direction.EAST, 17));
        maxPerCommand = 20; // se lee en cada uso: /cc reload lo cambia
        expansion.expand(city.id(), Direction.EAST, 17);
        assertEquals(67, territory().width());
    }

    @Test
    void noSuperaElMaximoDelNivel() {
        for (int i = 0; i < 3; i++) {
            expansion.expand(city.id(), Direction.EAST, 16); // 50 → 98
        }
        CityException e = assertThrows(CityException.class, () -> expansion.expand(city.id(), Direction.EAST, 3));
        assertEquals("territory.too-big", e.getKey());
        assertEquals(98, territory().width());
        assertEquals(3, economy.charges.size(), "La fallida no cobra");
    }

    @Test
    void noChocaConOtraCiudad() {
        cities.createCity("Fresno", new CityLocation("world", 60, 64, 0, 0, 0)); // x 35..84
        CityException e = assertThrows(CityException.class, () -> expansion.expand(city.id(), Direction.EAST, 11));
        assertEquals("territory.conflict", e.getKey());
        assertTrue(e.getMessage().contains("Fresno"), e.getMessage());
        expansion.expand(city.id(), Direction.EAST, 10); // queda pegada (x ..34): se permite
        assertEquals(34, territory().maxX());
    }

    @Test
    void soloCiudadActiva() {
        cities.setState(city.id(), CityState.INACTIVE, StateChange.Cause.ADMIN);
        assertThrows(CityException.class, () -> expansion.expand(city.id(), Direction.SOUTH, 5));
        assertTrue(economy.charges.isEmpty());
    }

    @Test
    void ciudadEnEliminacion() {
        City borrando = new City(UUID.randomUUID(), "Vandellos", "vandellos", Instant.EPOCH, CityState.ACTIVE,
                new CityLocation("world", 1000, 64, 0, 0, 0), null, true);
        cities.load(List.of(borrando));
        territories.put(borrando.id(), Territory.centered("world", 1000, 0, 50, 50));
        assertThrows(CityException.class, () -> expansion.expand(borrando.id(), Direction.SOUTH, 5));
    }

    @Test
    void sinFondosNoCambiaNada() {
        economy.result = ChargeResult.INSUFFICIENT_FUNDS;
        Territory before = territory();
        CityException e = assertThrows(CityException.class, () -> expansion.expand(city.id(), Direction.WEST, 5));
        assertEquals("expand.insufficient-funds", e.getKey());
        assertTrue(e.getMessage().contains("2000"), e.getMessage());
        assertEquals(before, territory());
        assertTrue(events.isEmpty());
    }

    @Test
    void siResidenceFallaSeDevuelveElCobro() {
        residence.deleteRegion(city.id()); // la región ya no existe: resizeRegion devuelve false
        Territory before = territory();
        assertThrows(CityException.class, () -> expansion.expand(city.id(), Direction.WEST, 5));
        assertEquals(List.of(2000L), economy.charges);
        assertEquals(List.of(2000L), economy.refunds);
        assertEquals(before, territory());
        assertTrue(events.isEmpty());
    }

    @Test
    void costeRedondeadoHaciaArriba() {
        price = 0.1;
        assertEquals(3, expansion.cost(1, 30, 1), "0.1 × 30 = 3 exacto (con double saldría 3.0000000000000004 → 4)");
        price = 2.5;
        assertEquals(8, expansion.cost(1, 3, 1), "7.5 → 8");
        price = 0;
        assertEquals(0, expansion.cost(16, 100, 1));
    }

    @Test
    void elPrecioPorBloqueDependeDelNivelDeLaCiudad() {
        level = 2;
        ExpansionService.Result result = expansion.expand(city.id(), Direction.NORTH, 10);
        assertEquals(3500, result.cost(), "10 bloques × lado de 50 × 7 (precio del nivel 2)");
    }

    @Test
    void noCortaUnaRegionDeResidenceDeUnJugador() {
        house = new RegionBounds("world", 30, 40, -5, 5); // el territorio llega hasta x = 24

        CityException e = assertThrows(CityException.class, () -> expansion.expand(city.id(), Direction.EAST, 10));
        assertEquals("territory.residence-cut", e.getKey());
        assertEquals(24, territory().maxX(), "El territorio sigue igual");
        assertTrue(economy.charges.isEmpty(), "La fallida no cobra");

        expansion.expand(city.id(), Direction.EAST, 16); // hasta x = 40: la casa queda entera dentro
        assertEquals(40, territory().maxX());
    }

    @Test
    void noSeCreaUnaCiudadQueCorteUnaRegionDeResidence() {
        house = new RegionBounds("world", 300, 340, 0, 10);

        CityException e = assertThrows(CityException.class,
                () -> cities.createCity("Fresno", new CityLocation("world", 280, 64, 0, 0, 0))); // x 255..304
        assertEquals("territory.residence-cut", e.getKey());
    }
}
