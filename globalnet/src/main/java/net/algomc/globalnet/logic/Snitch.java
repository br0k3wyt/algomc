package net.algomc.globalnet.logic;

import java.util.ArrayList;
import java.util.List;

/** A snitch (logs who comes and what they do) or a plug (overhears local chat). Plain Java. */
public final class Snitch {
    public enum Type { SNITCH, PLUG }

    public record Entry(long at, String action, String player, String detail, int x, int y, int z) {}

    public Type type;
    public String dimension;
    public int x, y, z;
    public int groupId;
    public String name;
    public long createdAt;
    public List<Entry> log = new ArrayList<>();
    /** Actions by the owning group's own members, kept apart so they don't drown out visitors. */
    public List<Entry> safeLog = new ArrayList<>();

    public Snitch() {}

    public Snitch(Type type, String dimension, int x, int y, int z, int groupId, String name, long createdAt) {
        this.type = type;
        this.dimension = dimension;
        this.x = x;
        this.y = y;
        this.z = z;
        this.groupId = groupId;
        this.name = name;
        this.createdAt = createdAt;
    }

    public String key() {
        return SnitchIndex.key(dimension, x, y, z);
    }

    /** Snitches watch a cube; plugs hear a sphere. */
    public boolean covers(String dim, double px, double py, double pz, int radius) {
        if (!dimension.equals(dim)) return false;
        double dx = px - (x + 0.5), dy = py - (y + 0.5), dz = pz - (z + 0.5);
        if (type == Type.PLUG) return dx * dx + dy * dy + dz * dz <= (double) radius * radius;
        return Math.abs(dx) <= radius + 0.5 && Math.abs(dy) <= radius + 0.5 && Math.abs(dz) <= radius + 0.5;
    }

    public void add(Entry e, int limit) {
        log.add(e);
        while (log.size() > limit) log.remove(0);
    }

    public void addSafe(Entry e, int limit) {
        if (safeLog == null) safeLog = new ArrayList<>();
        safeLog.add(e);
        while (safeLog.size() > limit) safeLog.remove(0);
    }
}
