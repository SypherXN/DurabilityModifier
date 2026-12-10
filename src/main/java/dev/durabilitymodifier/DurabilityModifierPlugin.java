package dev.durabilitymodifier;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Set;
import java.util.function.Consumer;
import java.util.logging.Level;
import org.bukkit.Material;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

public final class DurabilityModifierPlugin extends JavaPlugin {

    public record ReloadResult(boolean success, int loadedRules, int skippedRules, String errorMessage) {
    }

    private final Set<UUID> debugPlayers = ConcurrentHashMap.newKeySet();
    private volatile Settings settings;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        ReloadResult result = reloadSettings();
        if (!result.success()) {
            getLogger().warning("Falling back to default settings because config.yml failed to load.");
            this.settings = Settings.defaults();
        }

        getServer().getPluginManager().registerEvents(new ArmorDamageListener(this), this);
        DurabilityCommand command = new DurabilityCommand(this);
        var pluginCommand = getCommand("durabilitymodifier");
        if (pluginCommand != null) {
            pluginCommand.setExecutor(command);
            pluginCommand.setTabCompleter(command);
        }
    }

    public Settings settings() {
        return this.settings;
    }

    public ReloadResult reloadSettings() {
        File configFile = new File(getDataFolder(), "config.yml");
        YamlConfiguration config = new YamlConfiguration();
        try {
            config.load(configFile);
        } catch (IOException | InvalidConfigurationException | IllegalArgumentException ex) {
            getLogger().log(Level.WARNING, "Failed to load config.yml: " + ex.getMessage(), ex);
            return new ReloadResult(false, 0, 0, ex.getMessage());
        }

        Consumer<String> warn = getLogger()::warning;
        List<Rule> rules = new ArrayList<>();
        int skippedRules = 0;
        List<Map<?, ?>> rawRules = config.getMapList("rules");
        for (int i = 0; i < rawRules.size(); i++) {
            Rule rule = parseRule(rawRules.get(i), i, warn);
            if (rule != null) {
                rules.add(rule);
            } else {
                skippedRules++;
            }
        }
        this.settings = new Settings(
                ConfigParsers.parseFiniteInt(config.get("max-loss-per-hit"), 1, "max-loss-per-hit", warn),
                clamp(ConfigParsers.parseFiniteDouble(config.get("multiplier"), 0.5, "multiplier", warn)),
                Math.max(0.0, ConfigParsers.parseFiniteDouble(config.get("floor"), 0.0, "floor", warn)),
                ConfigParsers.parseSkipChance(config.get("skip-chance"), 0.0, "skip-chance", warn),
                config.getBoolean("skip-elytra", true),
                config.getBoolean("skip-shields", true),
                List.copyOf(rules)
        );
        return new ReloadResult(true, rules.size(), skippedRules, null);
    }

    private Rule parseRule(Map<?, ?> raw, int index, Consumer<String> warn) {
        String prefix = "rules[" + index + "]";
        Double multiplier = ConfigParsers.parseRequiredFiniteDouble(raw.get("multiplier"), prefix + ".multiplier", warn);
        if (multiplier == null) {
            return null;
        }

        Material material = null;
        Object materialValue = raw.get("material");
        if (materialValue != null) {
            material = Material.matchMaterial(String.valueOf(materialValue));
            if (material == null) {
                getLogger().warning("Skipping rule with unknown material '" + materialValue + "'.");
                return null;
            }
        }

        String lore = raw.get("lore-contains") instanceof String s ? s : null;
        String name = raw.get("name-contains") instanceof String s ? s : null;
        Integer modelData = raw.get("custom-model-data") instanceof Number n ? n.intValue() : null;
        Integer maxLoss = ConfigParsers.parseOptionalFiniteInt(raw.get("max-loss"), prefix + ".max-loss", warn);

        if (material == null && lore == null && name == null && modelData == null) {
            getLogger().warning("Skipping rule without any match condition (material, lore-contains, name-contains, custom-model-data).");
            return null;
        }
        return new Rule(material, lore, name, modelData, clamp(multiplier), maxLoss);
    }

    private static double clamp(double value) {
        return Math.max(0, value);
    }

    public boolean isDebug(Player player) {
        return this.debugPlayers.contains(player.getUniqueId());
    }

    public boolean toggleDebug(Player player) {
        UUID id = player.getUniqueId();
        if (!this.debugPlayers.remove(id)) {
            this.debugPlayers.add(id);
            return true;
        }
        return false;
    }

    public String ruleSummary() {
        return this.settings.rules().size() + " rule(s)";
    }
}
