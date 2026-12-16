package net.algomc.banished.logic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class BanishedLogicTest {
    private static final PearlClock.Settings S = new PearlClock.Settings(2, 2, 21, 12, 21, 5, 8);
    private static final long DAY = PearlClock.DAY;

    @Test
    void drainRisesAtDay21ThenEvery12Days() {
        assertEquals(2, PearlClock.drainPerDay(0, S));
        assertEquals(2, PearlClock.drainPerDay(20.9, S));
        assertEquals(3, PearlClock.drainPerDay(21, S));
        assertEquals(3, PearlClock.drainPerDay(32.9, S));
        assertEquals(4, PearlClock.drainPerDay(33, S));
        assertEquals(5, PearlClock.drainPerDay(45, S));
    }

    @Test
    void startAndCap() {
        assertEquals(4, PearlClock.startEssence(S));
        assertEquals(42, PearlClock.capEssence(0, 0, S));
        assertEquals(63, PearlClock.capEssence(21, 0, S));
        assertEquals(10, PearlClock.capEssence(0, 16, S)); // 5 days minimum
        assertEquals(10, PearlClock.capEssence(0, 99, S));
        assertEquals(16, PearlClock.reducibleDays(0, S));
        assertEquals(0, PearlClock.reducibleDays(16, S));
    }

    @Test
    void newPearlLastsTwoDays() {
        assertEquals(2 * DAY, PearlClock.millisLeft(4, 0, S), 1000);
        double e = 4;
        long served = 0;
        for (int h = 0; h < 48; h++) {
            e = PearlClock.drain(e, served, 3_600_000L, S);
            served += 3_600_000L;
        }
        assertEquals(0, e, 1e-9);
    }

    @Test
    void timeLeftFollowsRisingDrain() {
        // At day 20 with 5 essence: 1 day at 2/day uses 2, then 3 left at 3/day = 1 more day.
        assertEquals(2 * DAY, PearlClock.millisLeft(5, 20 * DAY, S), 1000);
        assertEquals("1d:2h:3m", PearlClock.formatDhm(DAY + 2 * 3_600_000L + 3 * 60_000L));
    }

    @Test
    void essenceBankIsResinStyle() {
        long h8 = 8 * 3_600_000L;
        EssenceBank b = new EssenceBank();
        b.accrue(1000, h8, 3, false); // first sight starts the clock
        assertEquals(0, b.unclaimed);
        b.accrue(1000 + h8 + 5, h8, 3, false);
        assertEquals(1, b.unclaimed);
        b.accrue(1000 + 10 * h8, h8, 3, false);
        assertEquals(3, b.unclaimed);
        long full = 1000 + 10 * h8;
        assertEquals(-1, b.millisToNext(full, h8, 3));
        assertEquals(3, b.claimAll());
        b.accrue(full + h8 - 1, h8, 3, false);
        assertEquals(0, b.unclaimed);
        b.accrue(full + 5 * h8, h8, 3, true); // banished: nothing earned
        assertEquals(0, b.unclaimed);
    }

    @Test
    void damageLogKeepsMostRecentFirst() {
        DamageLog log = new DamageLog();
        UUID v = UUID.randomUUID(), a = UUID.randomUUID(), b = UUID.randomUUID();
        log.record(v, a, 0);
        log.record(v, b, 10_000);
        log.record(v, a, 20_000);
        log.record(v, v, 25_000);
        assertEquals(List.of(a, b), log.recentAttackers(v, 30_000, 30_000));
        assertEquals(List.of(a), log.recentAttackers(v, 45_000, 30_000));
        assertTrue(log.recentAttackers(v, 60_000, 30_000).isEmpty());
    }
}
