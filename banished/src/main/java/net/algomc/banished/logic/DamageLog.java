package net.algomc.banished.logic;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Who really hurt whom recently, so the right attacker gets the pearl. */
public final class DamageLog {
    private record Hit(UUID attacker, long at) {}

    private final Map<UUID, List<Hit>> hits = new HashMap<>();

    public void record(UUID victim, UUID attacker, long now) {
        if (victim.equals(attacker)) return;
        hits.computeIfAbsent(victim, k -> new ArrayList<>()).add(new Hit(attacker, now));
    }

    /** Attackers within the window, most recent first, each once. */
    public List<UUID> recentAttackers(UUID victim, long now, long windowMillis) {
        List<Hit> list = hits.get(victim);
        LinkedHashSet<UUID> out = new LinkedHashSet<>();
        if (list == null) return List.of();
        for (int i = list.size() - 1; i >= 0; i--) {
            Hit h = list.get(i);
            if (now - h.at() <= windowMillis) out.add(h.attacker());
        }
        return new ArrayList<>(out);
    }

    public void clear(UUID victim) {
        hits.remove(victim);
    }

    public void prune(long now, long windowMillis) {
        hits.values().forEach(l -> l.removeIf(h -> now - h.at() > windowMillis));
        hits.values().removeIf(List::isEmpty);
    }
}
