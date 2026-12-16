package net.algomc.reinforcement.logic;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Reinforcements of one dimension, stored in region files of 32x32 chunks (r.X.Z.dat) that load on first use
 * and unload when idle. Plain Java so it can move to another server platform unchanged.
 */
public final class ReinforcementStore {
    private static final int VERSION = 1;
    private static final long IDLE_MILLIS = 10 * 60_000L;

    private final Path dir;
    private final Map<Long, Region> regions = new HashMap<>();

    public ReinforcementStore(Path dir) {
        this.dir = dir;
    }

    private static final class Region {
        final int rx, rz;
        final Map<Long, Reinforcement> entries = new HashMap<>();
        boolean dirty;
        long lastAccess;

        Region(int rx, int rz) {
            this.rx = rx;
            this.rz = rz;
        }
    }

    public static long pack(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFF);
    }

    public static int unpackX(long p) { return (int) (p >> 38); }
    public static int unpackZ(long p) { return (int) (p << 26 >> 38); }
    public static int unpackY(long p) { return (int) (p << 52 >> 52); }

    private static long regionKey(int rx, int rz) {
        return ((long) rx << 32) | (rz & 0xFFFFFFFFL);
    }

    private Region region(int x, int z, long now) {
        int rx = x >> 9, rz = z >> 9;
        long key = regionKey(rx, rz);
        Region r = regions.get(key);
        if (r == null) {
            r = load(rx, rz);
            regions.put(key, r);
        }
        r.lastAccess = now;
        return r;
    }

    private Path file(int rx, int rz) {
        return dir.resolve("r." + rx + "." + rz + ".dat");
    }

    private Region load(int rx, int rz) {
        Region r = new Region(rx, rz);
        Path f = file(rx, rz);
        if (!Files.exists(f)) return r;
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(Files.newInputStream(f))))) {
            int version = in.readInt();
            if (version != VERSION) throw new IOException("unknown version " + version);
            int n = in.readInt();
            for (int i = 0; i < n; i++) {
                int x = in.readInt(), y = in.readInt(), z = in.readInt();
                int group = in.readInt();
                String tier = in.readUTF();
                float health = in.readFloat();
                long created = in.readLong();
                r.entries.put(pack(x, y, z), new Reinforcement(group, tier, health, created));
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read reinforcement region " + f, e);
        }
        return r;
    }

    private void write(Region r) throws IOException {
        Path f = file(r.rx, r.rz);
        if (r.entries.isEmpty()) {
            Files.deleteIfExists(f);
            return;
        }
        Files.createDirectories(dir);
        Path tmp = f.resolveSibling(f.getFileName() + ".tmp");
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(Files.newOutputStream(tmp))))) {
            out.writeInt(VERSION);
            out.writeInt(r.entries.size());
            for (Map.Entry<Long, Reinforcement> e : r.entries.entrySet()) {
                long p = e.getKey();
                Reinforcement v = e.getValue();
                out.writeInt(unpackX(p));
                out.writeInt(unpackY(p));
                out.writeInt(unpackZ(p));
                out.writeInt(v.groupId);
                out.writeUTF(v.tier);
                out.writeFloat(v.health);
                out.writeLong(v.createdAt);
            }
        }
        Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    public Reinforcement get(int x, int y, int z, long now) {
        return region(x, z, now).entries.get(pack(x, y, z));
    }

    public void put(int x, int y, int z, Reinforcement r, long now) {
        Region region = region(x, z, now);
        region.entries.put(pack(x, y, z), r);
        region.dirty = true;
    }

    /** Call after changing a reinforcement's fields in place. */
    public void markChanged(int x, int z, long now) {
        region(x, z, now).dirty = true;
    }

    public Reinforcement remove(int x, int y, int z, long now) {
        Region region = region(x, z, now);
        Reinforcement old = region.entries.remove(pack(x, y, z));
        if (old != null) region.dirty = true;
        return old;
    }

    /** True if any reinforcement lies in the given chunk. */
    public boolean anyInChunk(int cx, int cz, long now) {
        Region r = region(cx << 4, cz << 4, now);
        for (long p : r.entries.keySet()) {
            if ((unpackX(p) >> 4) == cx && (unpackZ(p) >> 4) == cz) return true;
        }
        return false;
    }

    public void forEachLoaded(BiConsumer<Long, Reinforcement> consumer) {
        for (Region r : regions.values()) {
            r.entries.forEach(consumer);
        }
    }

    /** Writes dirty regions and drops idle clean ones. */
    public void save(long now) {
        Iterator<Region> it = regions.values().iterator();
        while (it.hasNext()) {
            Region r = it.next();
            if (r.dirty) {
                try {
                    write(r);
                    r.dirty = false;
                } catch (IOException e) {
                    throw new UncheckedIOException("Could not write reinforcement region " + file(r.rx, r.rz), e);
                }
            }
            if (!r.dirty && now - r.lastAccess > IDLE_MILLIS) {
                it.remove();
            }
        }
    }

    public int loadedRegions() {
        return regions.size();
    }
}
