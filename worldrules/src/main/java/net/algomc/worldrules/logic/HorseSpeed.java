package net.algomc.worldrules.logic;

/** Horse speed rolls skewed towards the fast end, and the ride-up ramp. Plain Java. */
public final class HorseSpeed {
    private HorseSpeed() {}

    /** Blocks per second for one point of the movement_speed attribute on a horse. */
    public static final double BPS_PER_ATTRIBUTE = 42.157;

    /**
     * Rolls a top speed in blocks/s between min and max so that {@code share} of horses are at or above
     * {@code target}. u is a uniform random number in [0, 1).
     */
    public static double roll(double u, double min, double max, double target, double share) {
        double f0 = Math.max(1e-6, Math.min(1 - 1e-6, (target - min) / (max - min)));
        double k = Math.log(1 - share) / Math.log(f0);
        double x = Math.pow(Math.max(0, Math.min(1, u)), 1.0 / k);
        return min + (max - min) * x;
    }

    /**
     * Classic foal formula: (parent A + parent B + a third value) / 3, where the third value is the low end, the middle
     * or the top of the stat's range (one in three each). Breeding two good horses reliably keeps most of their quality,
     * and a lucky top roll moves the line up a little.
     */
    public static double offspring(double a, double b, double min, double max, int outcome) {
        a = Math.max(min, Math.min(max, a));
        b = Math.max(min, Math.min(max, b));
        double third = switch (outcome) {
            case 0 -> min;
            case 1 -> (min + max) / 2;
            default -> max;
        };
        return (a + b + third) / 3.0;
    }

    /** Extra speed fraction from stride: none until fullSpeedTicks >= delay, then rising to stride over rampTicks. */
    public static double strideBonus(int fullSpeedTicks, int delayTicks, int rampTicks, double stride) {
        if (fullSpeedTicks <= delayTicks) return 0;
        double t = Math.min(1.0, (fullSpeedTicks - delayTicks) / (double) Math.max(1, rampTicks));
        return stride * t;
    }

    /** Speed multiplier for a ramp value in [0, 1]: starts at startFraction, reaches 1 at full ramp. */
    public static double multiplier(double ramp, double startFraction) {
        double r = Math.max(0, Math.min(1, ramp));
        return startFraction + (1 - startFraction) * r;
    }
}
