package com.mineglicht.citycore.ability.internal.catalog;

import java.util.ArrayList;
import java.util.List;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import com.mineglicht.citycore.ability.api.AbilityContext;
import com.mineglicht.citycore.ability.internal.AbilityTools;
import com.mineglicht.citycore.ability.internal.CatalogAbility;
import com.mineglicht.citycore.ability.internal.SettingsReader;

/**
 * Muro: levanta un muro temporal de bloques entre quien la lanza y su objetivo (o hacia
 * donde mira, si no hay objetivo), atravesado a esa dirección. La dirección se ajusta al
 * eje más cercano (norte-sur o este-oeste) para que el muro no tenga huecos en diagonal.
 * Los bloques solo se ponen en aire o bloques reemplazables (TemporaryBlocks), y nunca donde
 * hay una criatura.
 * abilities.yml: distance (bloques delante), width, height, block, duration (segundos).
 */
public class WallAbility implements CatalogAbility<WallAbility.Settings> {

    public record Settings(int distance, int width, int height, Material block, int durationTicks) {
    }

    @Override
    public String id() {
        return "muro";
    }

    @Override
    public Settings parse(SettingsReader reader) {
        return new Settings(reader.positiveInt("distance"), reader.positiveInt("width"),
                reader.positiveInt("height"), reader.solidBlock("block"), reader.positiveTicks("duration"));
    }

    @Override
    public void execute(AbilityContext context, Settings settings, AbilityTools tools) {
        List<Block> wall = blocks(context, settings);
        if (wall.isEmpty()) {
            return;
        }
        // Nunca encima de alguien: lo dejaría encerrado y asfixiándose. Una sola búsqueda de
        // entidades alrededor del muro y luego se compara con cada bloque.
        Block first = wall.get(0);
        Block last = wall.get(wall.size() - 1);
        BoundingBox area = BoundingBox.of(first, last);
        List<BoundingBox> occupied = first.getWorld().getNearbyEntities(area, e -> e instanceof LivingEntity)
                .stream().map(e -> e.getBoundingBox()).toList();
        if (!occupied.isEmpty()) {
            wall.removeIf(block -> {
                BoundingBox box = BoundingBox.of(block);
                return occupied.stream().anyMatch(box::overlaps);
            });
        }
        tools.blocks().place(wall, settings.block().createBlockData(), settings.durationTicks());
    }

    /** Posiciones del muro: centro a "distance" bloques, a lo ancho y a lo alto desde los pies de quien la lanza. */
    static List<Block> blocks(AbilityContext context, Settings settings) {
        LivingEntity caster = context.caster();
        Location from = caster.getLocation();
        Vector direction = context.target() != null && context.target().getWorld().equals(caster.getWorld())
                ? context.target().getLocation().toVector().subtract(from.toVector())
                : from.getDirection();
        // Eje dominante: (dx, dz) es una de (±1, 0) o (0, ±1).
        int dx = 0;
        int dz = 0;
        if (Math.abs(direction.getX()) >= Math.abs(direction.getZ())) {
            dx = direction.getX() >= 0 ? 1 : -1;
        } else {
            dz = direction.getZ() >= 0 ? 1 : -1;
        }
        World world = caster.getWorld();
        int centerX = from.getBlockX() + dx * settings.distance();
        int centerZ = from.getBlockZ() + dz * settings.distance();
        int baseY = from.getBlockY();
        int start = -(settings.width() / 2);
        List<Block> result = new ArrayList<>(settings.width() * settings.height());
        for (int i = start; i < start + settings.width(); i++) {
            // Lo ancho va atravesado a la dirección: (-dz, dx).
            int x = centerX - dz * i;
            int z = centerZ + dx * i;
            for (int y = baseY; y < baseY + settings.height() && y < world.getMaxHeight(); y++) {
                result.add(world.getBlockAt(x, y, z));
            }
        }
        return result;
    }
}
