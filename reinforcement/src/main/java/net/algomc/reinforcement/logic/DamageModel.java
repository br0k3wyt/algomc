package net.algomc.reinforcement.logic;

/** Pure maths for reinforcement damage, maturing, decay and item return. */
public final class DamageModel {
    private DamageModel() {}

    public static final long DAY = 86_400_000L;

    /** 0 when freshly made, 1 when mature. */
    public static double maturity(Reinforcement r, Tier t, long now) {
        long total = t.matureMillis();
        if (total <= 0) return 1.0;
        return Math.max(0.0, Math.min(1.0, (now - r.createdAt) / (double) total));
    }

    public static long millisToMature(Reinforcement r, Tier t, long now) {
        return Math.max(0, r.createdAt + t.matureMillis() - now);
    }

    /**
     * Group inactivity multiplier: 1x while anyone was active in the last startDays, then 2x, rising by 1x
     * every further monthDays (2x at 2 months, 3x at 3 months, ...). Deleted groups use deletedMultiplier.
     */
    public static double decayMultiplier(boolean deleted, long inactiveMillis, DecaySettings s) {
        if (deleted) return s.deletedMultiplier;
        long days = inactiveMillis / DAY;
        if (days < s.startDays) return 1.0;
        return 2.0 + Math.floor((days - s.startDays) / (double) Math.max(1, s.monthDays));
    }

    /** Damage dealt by one player break: immature reinforcements take extra, falling linearly to 1 at maturity. */
    public static double damagePerBreak(Reinforcement r, Tier t, long now, double decay, double immatureMultiplier) {
        double m = maturity(r, t, now);
        double immature = 1.0 + (Math.max(1.0, immatureMultiplier) - 1.0) * (1.0 - m);
        return immature * decay;
    }

    /** Chance that a bypass break returns the material: the block's remaining health fraction. */
    public static double returnChance(Reinforcement r, Tier t) {
        if (t.hits <= 0) return 0;
        return Math.max(0.0, Math.min(1.0, r.health / t.hits));
    }

    public static final class DecaySettings {
        public int startDays = 60;
        public int monthDays = 30;
        public double deletedMultiplier = 4.0;
    }
}
