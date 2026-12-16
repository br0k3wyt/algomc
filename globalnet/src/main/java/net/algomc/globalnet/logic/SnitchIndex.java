package net.algomc.globalnet.logic;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Snitches by position, with a chunk index for fast "who covers this spot?" lookups. */
public final class SnitchIndex {
    private final Map<String, Snitch> byKey = new HashMap<>();
    private final Map<String, List<Snitch>> byChunk = new HashMap<>();

    public static String key(String dim, int x, int y, int z) {
        return dim + "|" + x + "|" + y + "|" + z;
    }

    private static String chunkKey(String dim, int cx, int cz) {
        return dim + "|" + cx + "|" + cz;
    }

    public void add(Snitch s) {
        remove(s.dimension, s.x, s.y, s.z);
        byKey.put(s.key(), s);
        byChunk.computeIfAbsent(chunkKey(s.dimension, s.x >> 4, s.z >> 4), k -> new ArrayList<>()).add(s);
    }

    public Snitch remove(String dim, int x, int y, int z) {
        Snitch s = byKey.remove(key(dim, x, y, z));
        if (s != null) {
            List<Snitch> l = byChunk.get(chunkKey(dim, x >> 4, z >> 4));
            if (l != null) {
                l.remove(s);
                if (l.isEmpty()) byChunk.remove(chunkKey(dim, x >> 4, z >> 4));
            }
        }
        return s;
    }

    public Snitch get(String dim, int x, int y, int z) {
        return byKey.get(key(dim, x, y, z));
    }

    public Collection<Snitch> all() {
        return byKey.values();
    }

    /** Snitches and plugs whose area covers the point. maxRadius must be at least the largest radius in use. */
    public List<Snitch> covering(String dim, double x, double y, double z, int snitchRadius, int plugRadius) {
        List<Snitch> out = new ArrayList<>();
        int reach = Math.max(snitchRadius, plugRadius) + 1;
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        for (int cx = (bx - reach) >> 4; cx <= (bx + reach) >> 4; cx++) {
            for (int cz = (bz - reach) >> 4; cz <= (bz + reach) >> 4; cz++) {
                List<Snitch> l = byChunk.get(chunkKey(dim, cx, cz));
                if (l == null) continue;
                for (Snitch s : l) {
                    if (s.covers(dim, x, y, z, s.type == Snitch.Type.PLUG ? plugRadius : snitchRadius)) out.add(s);
                }
            }
        }
        return out;
    }
}
