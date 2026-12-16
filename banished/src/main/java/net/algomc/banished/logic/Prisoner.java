package net.algomc.banished.logic;

import java.util.UUID;

/** One banished player and their pearl. Saved as JSON. */
public final class Prisoner {
    public UUID player;
    public String name;
    public UUID pearlId;
    public UUID killer;
    public String killerName;
    public long banishedAt;
    /** Real time served while the server was running. */
    public long servedMillis;
    public double essence;
    public int capReductionDays;
    /** Has been sent to the Nether at least once. */
    public boolean arrived;
    /** Freed while offline; finish freeing on next login. */
    public boolean freed;
    /** The overworld respawn point to give back on freedom, as JSON. */
    public String savedRespawn;
    public PearlLocation location = new PearlLocation();

    public double daysBanished() {
        return servedMillis / (double) PearlClock.DAY;
    }
}
