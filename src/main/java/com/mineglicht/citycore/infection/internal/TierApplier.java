package com.mineglicht.citycore.infection.internal;

import java.util.Map;
import java.util.function.Supplier;

import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import com.mineglicht.citycore.infection.api.InfectionService;
import com.mineglicht.citycore.infection.internal.InfectionSettings.Tier;

/**
 * Convierte un mob en infectado y dice de qué tier es (también es el InfectionService).
 * El tier se guarda en el PDC del mob (se guarda con él al descargar el chunk). Se ve como
 * un mob normal: los efectos no muestran partículas.
 */
public class TierApplier implements InfectionService {

    private final NamespacedKey tierKey;
    private final NamespacedKey rolledKey;
    private final NamespacedKey reinforcementKey;
    private final Supplier<InfectionSettings> settings;

    public TierApplier(Plugin plugin, Supplier<InfectionSettings> settings) {
        this.tierKey = new NamespacedKey(plugin, "infection-tier");
        this.rolledKey = new NamespacedKey(plugin, "infection-rolled");
        this.reinforcementKey = new NamespacedKey(plugin, "infection-reinforcement");
        this.settings = settings;
    }

    @Override
    public int tierOf(Entity entity) {
        if (entity == null) {
            return 0;
        }
        Integer tier = entity.getPersistentDataContainer().get(tierKey, PersistentDataType.INTEGER);
        return tier == null ? 0 : tier;
    }

    @Override
    public boolean isReinforcement(Entity entity) {
        return entity != null && entity.getPersistentDataContainer().has(reinforcementKey, PersistentDataType.BYTE);
    }

    /** true si ya tiró el dado de refuerzos (o es un refuerzo: nunca tira). */
    public boolean hasRolled(Entity entity) {
        return entity.getPersistentDataContainer().has(rolledKey, PersistentDataType.BYTE) || isReinforcement(entity);
    }

    /** Apunta que ya tiró el dado de refuerzos (se guarda con el mob). */
    public void markRolled(Entity entity) {
        entity.getPersistentDataContainer().set(rolledKey, PersistentDataType.BYTE, (byte) 1);
    }

    /** Marca un mob como refuerzo (nunca tira el dado). */
    public void markReinforcement(Entity entity) {
        entity.getPersistentDataContainer().set(reinforcementKey, PersistentDataType.BYTE, (byte) 1);
    }

    /** Aplica el tier (1 a 3): marca, vida extra (y vida llena) y efectos permanentes. */
    public void apply(LivingEntity entity, int tier) {
        Tier values = settings.get().tiers().get(tier);
        if (values == null) {
            return;
        }
        entity.getPersistentDataContainer().set(tierKey, PersistentDataType.INTEGER, tier);
        AttributeInstance maxHealth = entity.getAttribute(Attribute.MAX_HEALTH);
        if (maxHealth != null && values.healthBonus() > 0) {
            maxHealth.setBaseValue(maxHealth.getBaseValue() * (1 + values.healthBonus() / 100));
            entity.setHealth(maxHealth.getValue());
        }
        for (Map.Entry<String, Integer> effect : values.effects().entrySet()) {
            PotionEffectType type = effectType(effect.getKey());
            if (type != null) {
                entity.addPotionEffect(new PotionEffect(type, PotionEffect.INFINITE_DURATION, effect.getValue() - 1,
                        false, false, false));
            }
        }
    }

    /** Efecto por su nombre de Minecraft ("speed"), o null si no existe. */
    static PotionEffectType effectType(String name) {
        NamespacedKey key = NamespacedKey.fromString(name);
        return key == null ? null : Registry.MOB_EFFECT.get(key);
    }
}
