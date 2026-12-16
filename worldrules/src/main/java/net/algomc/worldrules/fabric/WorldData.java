package net.algomc.worldrules.fabric;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Persistent world-rules state. */
public final class WorldData {
    /** Players who already got their first random spawn. */
    public Set<UUID> spawned = new HashSet<>();
    /** Every random spawn point handed out, so no two players share one. */
    public List<int[]> spawnPoints = new ArrayList<>();
    /** Last time each player triggered a raid. */
    public Map<UUID, Long> lastRaid = new HashMap<>();
}
