package net.algomc.reinforcement.logic;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class ReinforcementLogicTest {
    Tier stone = new Tier("stone", "Stone", "minecraft:stone", 50, 0.5, List.of("minecraft:overworld"));
    DamageModel.DecaySettings decay = new DamageModel.DecaySettings();

    @Test
    void decayFollowsTheDesign() {
        long day = DamageModel.DAY;
        assertEquals(1.0, DamageModel.decayMultiplier(false, 59 * day, decay));
        assertEquals(2.0, DamageModel.decayMultiplier(false, 60 * day, decay));
        assertEquals(2.0, DamageModel.decayMultiplier(false, 89 * day, decay));
        assertEquals(3.0, DamageModel.decayMultiplier(false, 90 * day, decay));
        assertEquals(4.0, DamageModel.decayMultiplier(false, 120 * day, decay));
        assertEquals(4.0, DamageModel.decayMultiplier(true, 0, decay));
    }

    @Test
    void maturingFallsFromMultiplierToOne() {
        Reinforcement r = new Reinforcement(1, "stone", 50, 0);
        assertEquals(3.0, DamageModel.damagePerBreak(r, stone, 0, 1.0, 3.0), 1e-9);
        assertEquals(2.0, DamageModel.damagePerBreak(r, stone, stone.matureMillis() / 2, 1.0, 3.0), 1e-9);
        assertEquals(1.0, DamageModel.damagePerBreak(r, stone, stone.matureMillis() * 2, 1.0, 3.0), 1e-9);
        assertEquals(2.0, DamageModel.damagePerBreak(r, stone, stone.matureMillis(), 2.0, 3.0), 1e-9);
    }

    @Test
    void returnChanceIsRemainingHealth() {
        Reinforcement r = new Reinforcement(1, "stone", 25, 0);
        assertEquals(0.5, DamageModel.returnChance(r, stone), 1e-9);
    }

    @Test
    void storeRoundTripsThroughRegionFiles() throws Exception {
        Path dir = Files.createTempDirectory("reinf");
        ReinforcementStore s = new ReinforcementStore(dir);
        s.put(-1000, -64, 5000, new Reinforcement(7, "iron", 300, 123), 0);
        s.put(15, 319, -16, new Reinforcement(8, "stone", 12.5f, 456), 0);
        s.save(0);
        ReinforcementStore t = new ReinforcementStore(dir);
        Reinforcement a = t.get(-1000, -64, 5000, 0);
        assertNotNull(a);
        assertEquals(7, a.groupId);
        assertEquals("iron", a.tier);
        assertEquals(12.5f, t.get(15, 319, -16, 0).health);
        assertTrue(t.anyInChunk(0, -1, 0));
        assertFalse(t.anyInChunk(1, -1, 0));
        t.remove(15, 319, -16, 0);
        t.save(0);
        assertNull(new ReinforcementStore(dir).get(15, 319, -16, 0));
    }

    @Test
    void packingRoundTrips() {
        int[][] cases = {{0, 0, 0}, {-1, -64, -1}, {29999999, 2047, -29999999}, {-30000000, -2048, 30000000 - 1}};
        for (int[] c : cases) {
            long p = ReinforcementStore.pack(c[0], c[1], c[2]);
            assertEquals(c[0], ReinforcementStore.unpackX(p));
            assertEquals(c[1], ReinforcementStore.unpackY(p));
            assertEquals(c[2], ReinforcementStore.unpackZ(p));
        }
    }
}
