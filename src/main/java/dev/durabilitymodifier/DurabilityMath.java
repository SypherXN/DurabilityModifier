package dev.durabilitymodifier;

/**
 * Pure compute-order math, deliberately free of any Bukkit types so it can be
 * unit tested without a server.
 */
public final class DurabilityMath {

    private DurabilityMath() {
    }

    /**
     * Applies the configured compute order:
     * <ol>
     *     <li>start from the event's damage</li>
     *     <li>per-hit cap ({@code cap <= 0} disables it)</li>
     *     <li>global multiplier</li>
     *     <li>item multiplier (PDC and config rules already multiplied together)</li>
     *     <li>floor</li>
     * </ol>
     * Rounding happens separately in {@link #probabilisticRound(double, double)}.
     */
    public static double scale(double incoming, int cap, double globalMultiplier, double itemMultiplier, double floor) {
        if (incoming <= 0) {
            return 0;
        }
        double result = incoming;
        if (cap > 0) {
            result = Math.min(result, cap);
        }
        result *= Math.max(0, globalMultiplier);
        result *= Math.max(0, itemMultiplier);
        return Math.max(result, Math.max(0, floor));
    }

    /**
     * Probabilistic rounding: 0.25 becomes 1 with a 25% chance and 0 otherwise.
     *
     * @param value the scaled damage
     * @param roll  a random value in {@code [0, 1)}
     */
    public static int probabilisticRound(double value, double roll) {
        if (value <= 0) {
            return 0;
        }
        double whole = Math.floor(value);
        double fraction = value - whole;
        int result = (int) Math.min(whole, Integer.MAX_VALUE);
        if (roll < fraction) {
            result++;
        }
        return result;
    }
}
