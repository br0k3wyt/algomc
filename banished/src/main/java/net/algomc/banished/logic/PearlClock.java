package net.algomc.banished.logic;

/** The pearl essence clock: drain rate, cap and time left. Plain Java, no Minecraft types. */
public final class PearlClock {
    public static final long DAY = 86_400_000L;

    /** Tunables, copied from the config. */
    public record Settings(double startDays, double baseDrainPerDay, double riseAfterDays, double riseEveryDays,
                           double capDays, double minCapDays, int goldPerCapDay) {}

    private PearlClock() {}

    /** Essence drained per day after this many days banished: 2, then 3 from day 21, then +1 every 12 days. */
    public static double drainPerDay(double daysBanished, Settings s) {
        if (daysBanished < s.riseAfterDays()) return s.baseDrainPerDay();
        return s.baseDrainPerDay() + 1 + Math.floor((daysBanished - s.riseAfterDays()) / s.riseEveryDays());
    }

    public static double startEssence(Settings s) {
        return s.startDays() * s.baseDrainPerDay();
    }

    /** Days the pearl can hold after the prisoner's gold reductions. */
    public static double capDays(int capReductionDays, Settings s) {
        return Math.max(s.minCapDays(), s.capDays() - capReductionDays);
    }

    /** Most essence the pearl can hold right now. */
    public static double capEssence(double daysBanished, int capReductionDays, Settings s) {
        return capDays(capReductionDays, s) * drainPerDay(daysBanished, s);
    }

    /** How many more days of reduction the prisoner can still buy. */
    public static int reducibleDays(int capReductionDays, Settings s) {
        return (int) Math.max(0, Math.floor(s.capDays() - s.minCapDays()) - capReductionDays);
    }

    /** Essence left after time passes, using the rate at the start (callers step in small slices). */
    public static double drain(double essence, long servedMillis, long elapsedMillis, Settings s) {
        double rate = drainPerDay(servedMillis / (double) DAY, s);
        return essence - rate * elapsedMillis / (double) DAY;
    }

    /** Real time until the essence runs out, following the rising drain. */
    public static long millisLeft(double essence, long servedMillis, Settings s) {
        long served = servedMillis;
        double left = essence;
        long total = 0;
        for (int guard = 0; guard < 10_000 && left > 0; guard++) {
            double days = served / (double) DAY;
            double rate = drainPerDay(days, s);
            // Time until the next rate change.
            double nextChangeDays;
            if (days < s.riseAfterDays()) nextChangeDays = s.riseAfterDays();
            else nextChangeDays = s.riseAfterDays() + (Math.floor((days - s.riseAfterDays()) / s.riseEveryDays()) + 1) * s.riseEveryDays();
            long untilChange = (long) Math.ceil((nextChangeDays - days) * DAY);
            long untilEmpty = (long) Math.ceil(left / rate * DAY);
            if (untilEmpty <= untilChange) return total + untilEmpty;
            left -= rate * untilChange / (double) DAY;
            total += untilChange;
            served += untilChange;
        }
        return total;
    }

    /** days:hours:minutes, as shown on the pearl. */
    public static String formatDhm(long millis) {
        long m = Math.max(0, millis) / 60_000L;
        return (m / 1440) + "d:" + (m / 60 % 24) + "h:" + (m % 60) + "m";
    }
}
