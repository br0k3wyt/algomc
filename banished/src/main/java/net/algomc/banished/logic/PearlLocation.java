package net.algomc.banished.logic;

import java.util.UUID;

/** Last known place of a pearl. */
public final class PearlLocation {
    public enum Kind { PLAYER, GROUND, CONTAINER, ITEM_FRAME, UNKNOWN }

    public Kind kind = Kind.UNKNOWN;
    public String dimension;
    public int x, y, z;
    public UUID holder;
    public String holderName;
    /** What the container is ("chest", "barrel", ...). */
    public String container;
    public long seenAt;

    public void set(Kind kind, String dimension, int x, int y, int z, long now) {
        this.kind = kind;
        this.dimension = dimension;
        this.x = x;
        this.y = y;
        this.z = z;
        this.seenAt = now;
        if (kind != Kind.PLAYER) {
            holder = null;
            holderName = null;
        }
        if (kind != Kind.CONTAINER) container = null;
    }
}
