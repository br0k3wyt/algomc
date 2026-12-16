package net.algomc.worldrules.logic;

import java.util.List;
import java.util.Random;

/** Picks random points in a disc, keeping away from earlier spawns. Plain Java. */
public final class SpawnPicker {
    private SpawnPicker() {}

    public record Point(int x, int z) {}

    public static Point randomInDisc(Random random, double radius) {
        double r = radius * Math.sqrt(random.nextDouble());
        double a = random.nextDouble() * Math.PI * 2;
        return new Point((int) Math.floor(r * Math.cos(a)), (int) Math.floor(r * Math.sin(a)));
    }

    public static boolean farFromAll(Point p, List<int[]> used, int minDistance) {
        long min2 = (long) minDistance * minDistance;
        for (int[] u : used) {
            long dx = u[0] - p.x(), dz = u[1] - p.z();
            if (dx * dx + dz * dz < min2) return false;
        }
        return true;
    }

    /** Point on the circle edge, moved `inset` blocks inward, in the direction of (x, z). */
    public static double[] clampToCircle(double x, double z, double radius, double inset) {
        double d = Math.sqrt(x * x + z * z);
        if (d <= radius) return null;
        double target = Math.max(0, radius - inset);
        return new double[] {x / d * target, z / d * target};
    }
}
