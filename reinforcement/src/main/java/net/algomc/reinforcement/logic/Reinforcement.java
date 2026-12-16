package net.algomc.reinforcement.logic;

public final class Reinforcement {
    public int groupId;
    public String tier;
    public float health;
    /** When the reinforcement was made (or last fully repaired by hand); maturing counts from here. */
    public long createdAt;

    public Reinforcement(int groupId, String tier, float health, long createdAt) {
        this.groupId = groupId;
        this.tier = tier;
        this.health = health;
        this.createdAt = createdAt;
    }
}
