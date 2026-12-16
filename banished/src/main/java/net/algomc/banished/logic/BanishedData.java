package net.algomc.banished.logic;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class BanishedData {
    public Map<UUID, Prisoner> prisoners = new HashMap<>();
    public Map<UUID, EssenceBank> essence = new HashMap<>();

    public Prisoner byPearl(UUID pearlId) {
        for (Prisoner p : prisoners.values()) {
            if (pearlId.equals(p.pearlId)) return p;
        }
        return null;
    }

    /** Banished and not yet freed. */
    public boolean isImprisoned(UUID player) {
        Prisoner p = prisoners.get(player);
        return p != null && !p.freed;
    }
}
