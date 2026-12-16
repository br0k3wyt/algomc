package net.algomc.worldrules.logic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;
import org.junit.jupiter.api.Test;

class HorseSpeedTest {
    @Test
    void seventyPercentAtOrAboveTarget() {
        Random r = new Random(1);
        int fast = 0, n = 200_000;
        for (int i = 0; i < n; i++) {
            double s = HorseSpeed.roll(r.nextDouble(), 4.74, 14.23, 10.5, 0.7);
            assertTrue(s >= 4.74 && s <= 14.23);
            if (s >= 10.5) fast++;
        }
        assertEquals(0.7, fast / (double) n, 0.01);
    }

    @Test
    void rampMultiplier() {
        assertEquals(0.3, HorseSpeed.multiplier(0, 0.3), 1e-9);
        assertEquals(1.0, HorseSpeed.multiplier(1, 0.3), 1e-9);
        assertEquals(0.65, HorseSpeed.multiplier(0.5, 0.3), 1e-9);
    }
}
