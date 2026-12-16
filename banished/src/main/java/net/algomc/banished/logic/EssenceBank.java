package net.algomc.banished.logic;

/** Resin-style Player Essence: one every interval, at most max unclaimed, nothing earned while full or banished. */
public final class EssenceBank {
    public int unclaimed;
    public long lastAccrual;

    public EssenceBank() {}

    public EssenceBank(int unclaimed, long lastAccrual) {
        this.unclaimed = unclaimed;
        this.lastAccrual = lastAccrual;
    }

    /** Brings the bank up to date. While full (or paused) the timer doesn't run. */
    public void accrue(long now, long intervalMillis, int max, boolean paused) {
        if (lastAccrual == 0 || paused || unclaimed >= max) {
            lastAccrual = now;
            if (unclaimed > max) unclaimed = max;
            return;
        }
        long n = (now - lastAccrual) / intervalMillis;
        if (n <= 0) return;
        if (unclaimed + n >= max) {
            unclaimed = max;
            lastAccrual = now;
        } else {
            unclaimed += (int) n;
            lastAccrual += n * intervalMillis;
        }
    }

    /** Time until the next essence, or -1 while full. */
    public long millisToNext(long now, long intervalMillis, int max) {
        if (unclaimed >= max) return -1;
        return Math.max(0, lastAccrual + intervalMillis - now);
    }

    public int claimAll() {
        int n = unclaimed;
        unclaimed = 0;
        return n;
    }
}
