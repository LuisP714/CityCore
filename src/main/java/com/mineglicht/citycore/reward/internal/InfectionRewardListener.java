package com.mineglicht.citycore.reward.internal;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;

import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.ItemStack;

import com.mineglicht.citycore.core.message.MessageService;
import com.mineglicht.citycore.infection.api.InfectionService;
import com.mineglicht.citycore.jp.api.JpEarningService;
import com.mineglicht.citycore.jp.api.JpService;
import com.mineglicht.citycore.reward.internal.RewardSettings.Drop;
import com.mineglicht.citycore.reward.internal.RewardSettings.Range;

/**
 * Recompensas por matar infectados (sección infection de rewards.yml). Solo si los mató un
 * jugador que no está en creativo.
 *
 * - JP: los del tier (o los de refuerzo), pedidos a SYS-03 con el enfriamiento de matar mobs.
 *   jp/ no da el JP normal por los infectados, así que nunca se suman los dos.
 * - Drops extra según el tier; los refuerzos no sueltan drops extra.
 *
 * Qué es un infectado lo dice la infección (InfectionService); qué se gana, este módulo.
 */
public class InfectionRewardListener implements Listener {

    private final Supplier<RewardSettings> settings;
    private final InfectionService infection;
    private final JpEarningService earning;
    private final JpService jp;
    private final MessageService messages;

    public InfectionRewardListener(Supplier<RewardSettings> settings, InfectionService infection,
                                   JpEarningService earning, JpService jp, MessageService messages) {
        this.settings = settings;
        this.infection = infection;
        this.earning = earning;
        this.jp = jp;
        this.messages = messages;
    }

    /** Drops en HIGH: en MONITOR ya no se deben cambiar los drops. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDrops(EntityDeathEvent event) {
        LivingEntity entity = event.getEntity();
        if (!killedByPlayer(entity) || infection.isReinforcement(entity)) {
            return;
        }
        int tier = infection.tierOf(entity);
        if (tier == 0) {
            return;
        }
        List<Drop> drops = settings.get().infection().drops().getOrDefault(tier, List.of());
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (Drop drop : drops) {
            if (random.nextDouble() * 100 >= drop.chance()) {
                continue;
            }
            Material material = Material.matchMaterial(drop.item());
            if (material != null) {
                int amount = drop.min() + random.nextInt(drop.max() - drop.min() + 1);
                event.getDrops().add(new ItemStack(material, amount));
            }
        }
    }

    /** JP en MONITOR: solo cuenta la muerte que de verdad ocurrió. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onJp(EntityDeathEvent event) {
        LivingEntity entity = event.getEntity();
        if (!killedByPlayer(entity)) {
            return;
        }
        RewardSettings.Infection values = settings.get().infection();
        Range range;
        if (infection.isReinforcement(entity)) {
            range = values.reinforcementJp(); // un refuerzo infectado cuenta como refuerzo
        } else {
            int tier = infection.tierOf(entity);
            if (tier == 0) {
                return; // mob normal: su JP lo da jp/ como siempre
            }
            range = values.jp().get(tier);
        }
        if (range == null) {
            return;
        }
        Player killer = entity.getKiller();
        long earned = earning.earnFixed(killer.getUniqueId(), JpEarningService.MOB_KILL, range.roll(),
                "recompensa infectado");
        if (earned > 0) {
            messages.actionBar(killer, "reward.infection-jp", "amount", earned,
                    "balance", jp.getBalance(killer.getUniqueId()));
        }
    }

    private static boolean killedByPlayer(LivingEntity entity) {
        Player killer = entity.getKiller();
        return killer != null && killer.getGameMode() != GameMode.CREATIVE;
    }
}
