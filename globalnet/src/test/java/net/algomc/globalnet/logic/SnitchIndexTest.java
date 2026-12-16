package net.algomc.globalnet.logic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SnitchIndexTest {
    @Test
    void snitchCoversCubePlugCoversSphere() {
        SnitchIndex idx = new SnitchIndex();
        idx.add(new Snitch(Snitch.Type.SNITCH, "ow", 15, 64, 15, 1, "gate", 0));
        idx.add(new Snitch(Snitch.Type.PLUG, "ow", 100, 64, 100, 1, "bar", 0));
        // Corner of the 11-block cube, across a chunk border.
        assertEquals(1, idx.covering("ow", 26.5, 75, 26.5, 11, 8).size());
        assertTrue(idx.covering("ow", 28, 64, 15, 11, 8).isEmpty());
        assertTrue(idx.covering("nether", 15, 64, 15, 11, 8).isEmpty());
        // Plug: 8 blocks straight out yes, 6,6,0 diagonal (8.5) no.
        assertEquals(1, idx.covering("ow", 108.5, 64.5, 100.5, 11, 8).size());
        assertTrue(idx.covering("ow", 106.5, 64.5, 106.5, 11, 8).isEmpty());
        idx.remove("ow", 15, 64, 15);
        assertTrue(idx.covering("ow", 15, 64, 15, 11, 8).isEmpty());
    }

    @Test
    void logIsCapped() {
        Snitch s = new Snitch(Snitch.Type.SNITCH, "ow", 0, 0, 0, 1, "s", 0);
        for (int i = 0; i < 10; i++) s.add(new Snitch.Entry(i, "entry", "p", "", 0, 0, 0), 5);
        assertEquals(5, s.log.size());
        assertEquals(5, s.log.get(0).at());
    }
}
