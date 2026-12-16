package net.algomc.core.util;

/** Formats millisecond durations for players, e.g. "2h 5m" or "45s". */
public final class Durations {
    private Durations() {}

    public static String format(long millis) {
        if (millis < 0) millis = 0;
        long s = millis / 1000;
        long d = s / 86400; s %= 86400;
        long h = s / 3600; s %= 3600;
        long m = s / 60; s %= 60;
        StringBuilder b = new StringBuilder();
        if (d > 0) b.append(d).append("d ");
        if (h > 0) b.append(h).append("h ");
        if (m > 0 && d == 0) b.append(m).append("m ");
        if (s > 0 && d == 0 && h == 0) b.append(s).append("s ");
        if (b.isEmpty()) b.append("0s");
        return b.toString().trim();
    }
}
