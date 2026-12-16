package net.algomc.order.logic;

import java.util.UUID;

public final class PlayerRecord {
    public UUID uuid;
    public String name;
    public long firstSeen;
    public long lastSeen;
    public int personalGroupId = -1;
    /** The player's hidden private group, or -1 until first needed. */
    public int secretGroupId = -1;

    public PlayerRecord() {}

    public PlayerRecord(UUID uuid, String name, long now) {
        this.uuid = uuid;
        this.name = name;
        this.firstSeen = now;
        this.lastSeen = now;
    }
}
