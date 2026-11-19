package dev.durabilitymodifier;

import java.util.List;

/** Immutable snapshot of config.yml, replaced wholesale on reload. */
public record Settings(
        int maxLossPerHit,
        double multiplier,
        double floor,
        double skipChance,
        boolean skipElytra,
        boolean skipShields,
        List<Rule> rules
) {
}
