package net.algomc.reinforcement.logic;

import java.util.List;

/** A reinforcement material. Item ids are namespaced strings so this stays free of Minecraft types. */
public final class Tier {
    public String id;
    public String name;
    public String item;
    public int hits;
    public double matureHours;
    /** Dimensions the tier may be used in, e.g. "minecraft:overworld". Empty means everywhere. */
    public List<String> dimensions = List.of();

    public Tier() {}

    public Tier(String id, String name, String item, int hits, double matureHours, List<String> dimensions) {
        this.id = id;
        this.name = name;
        this.item = item;
        this.hits = hits;
        this.matureHours = matureHours;
        this.dimensions = dimensions;
    }

    public long matureMillis() {
        return (long) (matureHours * 3_600_000L);
    }

    public boolean allowedIn(String dimension) {
        return dimensions == null || dimensions.isEmpty() || dimensions.contains(dimension);
    }
}
