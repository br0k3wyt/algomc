package net.algomc.combat.logic;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Who is in combat and until when. Plain Java. */
public final class CombatTracker {
    private final Map<UUID, Long> taggedUntil = new HashMap<>();

    public void tag(UUID a, UUID b, long now, long durationMillis) {
        taggedUntil.put(a, now + durationMillis);
        taggedUntil.put(b, now + durationMillis);
    }

    public boolean isTagged(UUID player, long now) {
        Long until = taggedUntil.get(player);
        return until != null && until > now;
    }

    public long remaining(UUID player, long now) {
        Long until = taggedUntil.get(player);
        return until == null ? 0 : Math.max(0, until - now);
    }

    public void clear(UUID player) {
        taggedUntil.remove(player);
    }

    /** Removes expired tags and returns how many expired this call (for "no longer in combat" messages). */
    public java.util.List<UUID> expire(long now) {
        java.util.List<UUID> out = new java.util.ArrayList<>();
        taggedUntil.entrySet().removeIf(e -> {
            if (e.getValue() <= now) {
                out.add(e.getKey());
                return true;
            }
            return false;
        });
        return out;
    }
}
