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

    /** Speed multiplier for a ramp value in [0, 1]: starts at startFraction, reaches 1 at full ramp. */
    public static double multiplier(double ramp, double startFraction) {
        double r = Math.max(0, Math.min(1, ramp));
        return startFraction + (1 - startFraction) * r;
    }
}
