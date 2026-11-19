package dev.durabilitymodifier;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class DurabilityMathTest {

    private static final double DELTA = 1e-9;

    @Test
    void capIsAppliedBeforeTheMultipliers() {
        // 100 damage capped to 2 first, then halved -> 1.0.
        // Multiplying first would give 50 and then cap to 2, which is a different plugin.
        assertEquals(1.0, DurabilityMath.scale(100, 2, 0.5, 1.0, 0), DELTA);
    }

    @Test
    void multipliersStackMultiplicatively() {
        assertEquals(0.25, DurabilityMath.scale(1, 1, 0.5, 0.5, 0), DELTA);
    }

    @Test
    void zeroOrNegativeCapDisablesTheCap() {
        assertEquals(2.5, DurabilityMath.scale(5, 0, 0.5, 1.0, 0), DELTA);
        assertEquals(2.5, DurabilityMath.scale(5, -1, 0.5, 1.0, 0), DELTA);
    }

    @Test
    void floorIsAppliedAfterTheMultipliers() {
        assertEquals(0.25, DurabilityMath.scale(1, 1, 0.0, 1.0, 0.25), DELTA);
        // A floor must not raise a larger result.
        assertEquals(1.0, DurabilityMath.scale(1, 1, 1.0, 1.0, 0.25), DELTA);
    }

    @Test
    void capIsAHardCeilingAfterTheMultipliers() {
        // multiplier above 1 must not push the result past the cap
        assertEquals(1.0, DurabilityMath.scale(1, 1, 2.0, 1.0, 0), DELTA);
        assertEquals(1.0, DurabilityMath.scale(4, 1, 0.5, 4.0, 0), DELTA);
        // a floor above the cap is also overruled by the cap
        assertEquals(1.0, DurabilityMath.scale(1, 1, 1.0, 1.0, 5.0), DELTA);
    }

    @Test
    void negativeAndZeroDamageScaleToZero() {
        assertEquals(0, DurabilityMath.scale(0, 1, 0.5, 1.0, 1.0), DELTA);
        assertEquals(0, DurabilityMath.scale(-5, 1, 0.5, 1.0, 0), DELTA);
    }

    @Test
    void probabilisticRoundingUsesTheFractionAsAChance() {
        assertEquals(1, DurabilityMath.probabilisticRound(0.25, 0.24));
        assertEquals(0, DurabilityMath.probabilisticRound(0.25, 0.25));
        assertEquals(0, DurabilityMath.probabilisticRound(0.25, 0.99));
    }

    @Test
    void wholeAndZeroValuesRoundSafely() {
        assertEquals(3, DurabilityMath.probabilisticRound(3.0, 0.99));
        assertEquals(0, DurabilityMath.probabilisticRound(0, 0.0));
        assertEquals(0, DurabilityMath.probabilisticRound(-1, 0.0));
    }

    @Test
    void defaultConfigTurnsAnEightDamageHitIntoAHalfChanceOfOne() {
        // Default config: max-loss-per-hit 1, multiplier 0.5 -> 0.5 scaled damage.
        double scaled = DurabilityMath.scale(8, 1, 0.5, 1.0, 0);
        assertEquals(0.5, scaled, DELTA);
        assertEquals(1, DurabilityMath.probabilisticRound(scaled, 0.49));
        assertEquals(0, DurabilityMath.probabilisticRound(scaled, 0.5));
    }
}
