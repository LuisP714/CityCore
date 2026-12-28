package com.mineglicht.citycore.ability.internal;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.logging.Logger;

import org.bukkit.Particle;
import org.bukkit.configuration.ConfigurationSection;

import com.mineglicht.citycore.ability.api.AbilityContext;

/**
 * Las habilidades disponibles con sus valores de abilities.yml, leídos y comprobados
 * una vez al arrancar y en cada /cc reload. Si algo está mal, load lanza el error y
 * se mantienen los valores anteriores (se cambia todo de una vez al final).
 *
 * Una habilidad programada que no está en abilities.yml queda desactivada; una que
 * está en abilities.yml pero aún no está programada se ignora (el catálogo se puede
 * ir rellenando antes que el código). Las dos cosas se avisan en la consola.
 */
public class AbilityCatalog {

    /** Valores comunes a todas: enfriamiento y aviso previo, en ticks. */
    public record Common(long cooldownTicks, long warningTicks) {
    }

    /** Aviso previo, igual para todas: sonido y partículas sobre quien la lanza. */
    public record Warning(String sound, Particle particle, int particleCount) {
    }

    /** Una habilidad lista para usar, con sus valores. */
    public record Loaded<S>(CatalogAbility<S> ability, S settings, Common common) {

        public void execute(AbilityContext context, AbilityTools tools) {
            ability.execute(context, settings, tools);
        }
    }

    private record Snapshot(Map<String, Loaded<?>> abilities, Warning warning, int testTargetRange) {
    }

    private final List<CatalogAbility<?>> implemented;
    private final Logger logger;
    private volatile Snapshot snapshot = new Snapshot(Map.of(), null, 0);

    /** @param implemented las habilidades programadas */
    public AbilityCatalog(List<CatalogAbility<?>> implemented, Logger logger) {
        this.implemented = List.copyOf(implemented);
        this.logger = logger;
    }

    /** Lee abilities.yml entero (la raíz del archivo). */
    public void load(ConfigurationSection root) {
        Warning warning = readWarning(section(root, "warning", "warning"));
        int range = new SettingsReader(section(root, "test-command", "test-command"), "test-command")
                .positiveInt("target-range");
        ConfigurationSection configured = section(root, "abilities", "abilities");

        Map<String, Loaded<?>> loaded = new LinkedHashMap<>();
        for (CatalogAbility<?> ability : implemented) {
            ConfigurationSection section = configured.getConfigurationSection(ability.id());
            if (section == null) {
                logger.warning("Habilidades: '" + ability.id() + "' está programada pero no está en abilities.yml;"
                        + " queda desactivada.");
                continue;
            }
            loaded.put(ability.id(), load(ability, section));
        }
        for (String id : configured.getKeys(false)) {
            if (!loaded.containsKey(id) && implemented.stream().noneMatch(a -> a.id().equals(id))) {
                logger.warning("Habilidades: '" + id + "' está en abilities.yml pero aún no está programada; se ignora.");
            }
        }
        snapshot = new Snapshot(Collections.unmodifiableMap(loaded), warning, range);
    }

    private static <S> Loaded<S> load(CatalogAbility<S> ability, ConfigurationSection section) {
        SettingsReader reader = new SettingsReader(section, "abilities." + ability.id());
        Common common = new Common(reader.ticks("cooldown"), reader.ticks("warning"));
        return new Loaded<>(ability, ability.parse(reader), common);
    }

    public Optional<Loaded<?>> get(String id) {
        return Optional.ofNullable(snapshot.abilities().get(id));
    }

    public Set<String> ids() {
        return snapshot.abilities().keySet();
    }

    public Warning warning() {
        return snapshot.warning();
    }

    /** Distancia a la que /cc ability busca el objetivo al que miras. */
    public int testTargetRange() {
        return snapshot.testTargetRange();
    }

    private static Warning readWarning(ConfigurationSection section) {
        String sound = section.getString("sound");
        if (sound == null || !sound.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) {
            throw new IllegalStateException("La clave 'warning.sound' de abilities.yml debe ser un sonido como"
                    + " \"minecraft:block.note_block.chime\".");
        }
        SettingsReader reader = new SettingsReader(section, "warning");
        return new Warning(sound, reader.particle("particle"), reader.positiveInt("particle-count"));
    }

    private static ConfigurationSection section(ConfigurationSection parent, String key, String path) {
        ConfigurationSection section = parent.getConfigurationSection(key);
        if (section == null) {
            throw new IllegalStateException("Falta la sección '" + path + "' en abilities.yml.");
        }
        return section;
    }
}
