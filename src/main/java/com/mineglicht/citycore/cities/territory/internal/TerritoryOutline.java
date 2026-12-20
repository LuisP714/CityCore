package com.mineglicht.citycore.cities.territory.internal;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleFunction;
import java.util.function.IntSupplier;

import org.bukkit.Color;
import org.bukkit.HeightMap;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import com.destroystokyo.paper.ParticleBuilder;
import com.mineglicht.citycore.cities.territory.api.Direction;
import com.mineglicht.citycore.cities.territory.api.Territory;

/**
 * Dibuja el borde de un territorio con partículas, solo para un jugador y
 * durante territory.outline.duration segundos. Es una ayuda visual, no una regla.
 *
 * Para que sea barato:
 * - Las partículas solo las recibe ese jugador (nadie más recibe paquetes).
 * - La altura de cada punto se calcula una vez al empezar, con el mapa de alturas
 *   que el servidor ya tiene; los puntos en chunks sin cargar se saltan (no se cargan).
 * - Un jugador solo tiene un borde a la vez: uno nuevo cancela el anterior.
 * - La tarea se cancela sola si el jugador se desconecta o cambia de mundo.
 *
 * Se usa desde el hilo principal.
 */
public class TerritoryOutline {

    /** Cada cuántos ticks se vuelve a dibujar (10 = medio segundo; las partículas duran ~1 s). */
    private static final long REDRAW_TICKS = 10;
    private static final Particle.DustOptions BORDER = new Particle.DustOptions(Color.LIME, 1.5f);
    private static final Particle.DustOptions NEW_SIDE = new Particle.DustOptions(Color.YELLOW, 1.5f);

    /** Punto del borde: coordenadas del límite entre bloques; highlight = lado recién añadido. */
    public record Point(double x, double z, boolean highlight) {
    }

    private final Plugin plugin;
    private final BooleanSupplier showOnChange;
    private final IntSupplier durationSeconds;
    private final IntSupplier spacing;
    private final Map<UUID, BukkitTask> active = new HashMap<>();

    /** Los valores de config.yml (territory.outline.*) se leen en cada uso. */
    public TerritoryOutline(Plugin plugin, BooleanSupplier showOnChange, IntSupplier durationSeconds,
                            IntSupplier spacing) {
        this.plugin = plugin;
        this.showOnChange = showOnChange;
        this.durationSeconds = durationSeconds;
        this.spacing = spacing;
    }

    /** Tras crear o expandir: muestra el borde si territory.outline.show-on-change está activo. */
    public void showOnChange(Player player, Territory territory, Direction newSide) {
        if (showOnChange.getAsBoolean()) {
            show(player, territory, newSide);
        }
    }

    /**
     * Muestra el borde al jugador. newSide (puede ser null) se dibuja en otro color.
     * El jugador debe estar en el mundo del territorio (si no, no lo vería).
     */
    public void show(Player player, Territory territory, Direction newSide) {
        World world = player.getWorld();
        if (!world.getName().equals(territory.world())) {
            return;
        }
        List<double[]> points = new ArrayList<>(); // x, y, z, highlight (1 o 0)
        for (Point point : perimeter(territory, spacing.getAsInt(), newSide)) {
            int blockX = (int) Math.floor(point.x());
            int blockZ = (int) Math.floor(point.z());
            if (!world.isChunkLoaded(blockX >> 4, blockZ >> 4)) {
                continue; // nunca cargar chunks solo para dibujar
            }
            double y = world.getHighestBlockYAt(blockX, blockZ, HeightMap.MOTION_BLOCKING_NO_LEAVES) + 1.2;
            points.add(new double[] {point.x(), y, point.z(), point.highlight() ? 1 : 0});
        }

        stop(player.getUniqueId());
        long redraws = Math.max(1, durationSeconds.getAsInt() * 20L / REDRAW_TICKS);
        UUID playerId = player.getUniqueId();
        BukkitTask task = plugin.getServer().getScheduler().runTaskTimer(plugin, new Runnable() {
            private long done;

            @Override
            public void run() {
                if (done++ >= redraws || !player.isOnline() || player.getWorld() != world) {
                    stop(playerId);
                    return;
                }
                for (double[] p : points) {
                    new ParticleBuilder(Particle.DUST)
                            .location(world, p[0], p[1], p[2])
                            .data(p[3] == 1 ? NEW_SIDE : BORDER)
                            .count(1)
                            .receivers(player)
                            .force(true) // visible a más de 32 bloques
                            .spawn();
                }
            }
        }, 0L, REDRAW_TICKS);
        active.put(playerId, task);
    }

    /** Cancela todos los bordes (al apagar el módulo). */
    public void stopAll() {
        active.values().forEach(BukkitTask::cancel);
        active.clear();
    }

    private void stop(UUID playerId) {
        BukkitTask task = active.remove(playerId);
        if (task != null) {
            task.cancel();
        }
    }

    /**
     * Puntos del perímetro, sobre el límite exterior de los bloques (un territorio
     * x 0..49 tiene el borde en x = 0 y x = 50). Uno cada spacing bloques; las
     * esquinas siempre están. Los puntos del lado newSide van marcados.
     */
    public static List<Point> perimeter(Territory territory, int spacing, Direction newSide) {
        if (spacing < 1) {
            throw new IllegalArgumentException("La separación entre partículas debe ser al menos 1.");
        }
        double west = territory.minX();
        double east = territory.maxX() + 1;
        double north = territory.minZ();
        double south = territory.maxZ() + 1;
        // Por clave "x,z" para no repetir las esquinas; el lado nuevo se añade el último y gana.
        Map<String, Point> points = new LinkedHashMap<>();
        for (Direction side : Direction.values()) {
            if (side != newSide) {
                addSide(points, side, west, east, north, south, spacing, false);
            }
        }
        if (newSide != null) {
            addSide(points, newSide, west, east, north, south, spacing, true);
        }
        return List.copyOf(points.values());
    }

    private static void addSide(Map<String, Point> points, Direction side, double west, double east,
                                double north, double south, int spacing, boolean highlight) {
        switch (side) {
            case NORTH -> addLine(points, west, east, spacing, x -> new Point(x, north, highlight));
            case SOUTH -> addLine(points, west, east, spacing, x -> new Point(x, south, highlight));
            case WEST -> addLine(points, north, south, spacing, z -> new Point(west, z, highlight));
            case EAST -> addLine(points, north, south, spacing, z -> new Point(east, z, highlight));
        }
    }

    private static void addLine(Map<String, Point> points, double from, double to, int spacing,
                                DoubleFunction<Point> at) {
        for (double v = from; v < to; v += spacing) {
            put(points, at.apply(v));
        }
        put(points, at.apply(to)); // la esquina final siempre
    }

    private static void put(Map<String, Point> points, Point point) {
        points.put(point.x() + "," + point.z(), point);
    }
}
