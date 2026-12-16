package net.algomc.banished.fabric;

import net.algomc.banished.logic.PearlClock;

public final class BanishedConfig {
    /** Damage from a player within this window counts toward who gets the pearl (also for falls, lava, ...). */
    public int damageLogSeconds = 30;

    // Pearl clock
    public double pearlStartDays = 2;
    public double baseDrainPerDay = 2;
    public double drainRiseAfterDays = 21;
    public double drainRiseEveryDays = 12;
    public double pearlCapDays = 21;
    public double pearlMinCapDays = 5;
    /** Gold ingots a prisoner pays to take one day off their pearl's cap. */
    public int goldPerCapDay = 8;

    // Player Essence
    public double essenceIntervalHours = 8;
    public int essenceMaxUnclaimed = 3;
    public double essenceSpoilDays = 7;
    /** Experience points a spoiled essence turns into. */
    public int spoiledEssenceXp = 10;

    // Ender pearls (needs a restart to change)
    public int enderPearlCooldownSeconds = 30;

    // Prison
    /** Random Nether arrival points land within this radius. */
    public double netherArrivalRadius = 19000;
    /** How far around a pearl's last known spot to look for it after it moves (hoppers, item frames). */
    public int pearlSearchRadius = 16;
    /** Right-clicking an enchanting table offers Enchanting or Pearl. */
    public boolean pearlScreenOnEnchantingTable = true;

    public PearlClock.Settings clock() {
        return new PearlClock.Settings(pearlStartDays, baseDrainPerDay, drainRiseAfterDays, drainRiseEveryDays,
            pearlCapDays, pearlMinCapDays, goldPerCapDay);
    }
}
