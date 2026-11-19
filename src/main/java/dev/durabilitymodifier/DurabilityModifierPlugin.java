package dev.durabilitymodifier;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Set;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

public final class DurabilityModifierPlugin extends JavaPlugin {

    private final Set<UUID> debugPlayers = ConcurrentHashMap.newKeySet();
    private volatile Settings settings;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        reloadSettings();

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

    public void reloadSettings() {
        reloadConfig();
        var config = getConfig();
        List<Rule> rules = new ArrayList<>();
        for (Map<?, ?> raw : config.getMapList("rules")) {
            Rule rule = parseRule(raw);
            if (rule != null) {
                rules.add(rule);
            }
        }
        this.settings = new Settings(
                config.getInt("max-loss-per-hit", 1),
                clamp(config.getDouble("multiplier", 0.5)),
                Math.max(0, config.getDouble("floor", 0.0)),
                Math.min(1, Math.max(0, config.getDouble("skip-chance", 0.0))),
                config.getBoolean("skip-elytra", true),
                config.getBoolean("skip-shields", true),
                List.copyOf(rules)
        );
    }

    private Rule parseRule(Map<?, ?> raw) {
        Object multiplier = raw.get("multiplier");
        if (!(multiplier instanceof Number number)) {
            getLogger().warning("Skipping rule without a numeric 'multiplier': " + raw);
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
        Integer maxLoss = raw.get("max-loss") instanceof Number n ? n.intValue() : null;

        if (material == null && lore == null && name == null && modelData == null) {
            getLogger().warning("Skipping rule without any match condition (material, lore-contains, name-contains, custom-model-data).");
            return null;
        }
        return new Rule(material, lore, name, modelData, clamp(number.doubleValue()), maxLoss);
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
