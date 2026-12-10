package dev.durabilitymodifier;

import java.util.function.Consumer;

/** Pure parsing helpers for numeric config values with finite-number validation. */
public final class ConfigParsers {

    private ConfigParsers() {
    }

    public static double parseFiniteDouble(Object raw, double defaultValue, String keyPath, Consumer<String> onInvalid) {
        if (raw == null) {
            return defaultValue;
        }
        if (raw instanceof Number n) {
            double value = n.doubleValue();
            if (Double.isFinite(value)) {
                return value;
            }
        }
        if (onInvalid != null) {
            onInvalid.accept("Invalid numeric value for '" + keyPath + "' (" + raw + "); using default " + defaultValue + ".");
        }
        return defaultValue;
    }

    public static Double parseRequiredFiniteDouble(Object raw, String keyPath, Consumer<String> onInvalid) {
        if (raw instanceof Number n) {
            double value = n.doubleValue();
            if (Double.isFinite(value)) {
                return value;
            }
        }
        if (onInvalid != null) {
            onInvalid.accept("Invalid or missing numeric value for '" + keyPath + "' (" + raw + "); skipping rule.");
        }
        return null;
    }

    public static int parseFiniteInt(Object raw, int defaultValue, String keyPath, Consumer<String> onInvalid) {
        if (raw == null) {
            return defaultValue;
        }
        if (raw instanceof Number n && Double.isFinite(n.doubleValue())) {
            return n.intValue();
        }
        if (onInvalid != null) {
            onInvalid.accept("Invalid numeric value for '" + keyPath + "' (" + raw + "); using default " + defaultValue + ".");
        }
        return defaultValue;
    }

    public static Integer parseOptionalFiniteInt(Object raw, String keyPath, Consumer<String> onInvalid) {
        if (raw == null) {
            return null;
        }
        if (raw instanceof Number n && Double.isFinite(n.doubleValue())) {
            return n.intValue();
        }
        if (onInvalid != null) {
            onInvalid.accept("Invalid numeric value for '" + keyPath + "' (" + raw + "); ignoring.");
        }
        return null;
    }

    public static double parseSkipChance(Object raw, double defaultValue, String keyPath, Consumer<String> onInvalid) {
        double value = parseFiniteDouble(raw, defaultValue, keyPath, onInvalid);
        return Math.min(1.0, Math.max(0.0, value));
    }
}
