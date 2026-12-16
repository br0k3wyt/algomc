package net.algomc.order.logic;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Everything Order persists, as one JSON document. */
public final class GroupData {
    public int nextId = 1;
    public Map<Integer, Group> groups = new LinkedHashMap<>();
    public Map<UUID, PlayerRecord> players = new LinkedHashMap<>();
}
