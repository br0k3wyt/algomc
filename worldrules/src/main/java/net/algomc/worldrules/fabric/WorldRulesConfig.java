package net.algomc.worldrules.fabric;

public final class WorldRulesConfig {
    // World
    /** Overworld is a circle of this radius around 0,0. */
    public double worldRadius = 30000;
    /** The Nether (prison) is a circle of this radius. */
    public double netherRadius = 20000;
    /** Random spawns land within this radius. */
    public double spawnRadius = 28000;
    /** No two random spawns closer than this many blocks. */
    public int spawnMinDistance = 32;
    /** Chunks of clearance from any reinforced block (1 = the 3x3 chunks around the spawn). */
    public int spawnReinforcementClearanceChunks = 1;
    public int spawnAttempts = 30;
    /** Also spawn randomly after dying without a working bed or anchor. */
    public boolean randomSpawnOnDeath = true;
    public boolean noPortals = true;
    public boolean endClosed = true;
    public boolean noEnderChestsOrShulkers = true;
    public boolean eggsNeverHatch = true;
    /** Mobs drop no experience when killed. */
    public boolean mobsDropNoXp = true;

    // Raids
    public int raidCooldownHours = 48;

    // Potions and arrows
    public double strengthDamagePerLevel = 1.0;
    public double weaknessDamagePerLevel = -1.0;
    /** Fire Resistance stops burning; fire, lava and hot floors deal this fraction of their damage. */
    public double fireResistanceFireDamageMultiplier = 0.5;
    /** Enchanted golden apples and totems give Fire Resistance II (immune to lava). Needs a restart. */
    public boolean gappleAndTotemFireResistanceII = true;
    public double harmingIDamage = 3.0;
    public double harmingIIDamage = 4.0;
    /** Chance a Harming arrow from a bow that isn't fully charged fails to apply Harming. */
    public double unchargedHarmingFailChance = 0.6;
    public boolean arrowsIgnoreInvulnerabilityFrames = true;
    /** Arrows with the same effect landing within this window apply it once. */
    public int arrowEffectWindowMillis = 1000;

    // Armor piercing (fraction of armor ignored)
    public double piercingArmorIgnore = 0.10;
    public double impalingThrownArmorIgnore = 0.10;
    public double impalingThrownWetArmorIgnore = 0.20;
    public double impalingMeleeWetArmorIgnore = 0.10;

    // Gliders
    public boolean noGliderBoosting = true;
    public boolean noGlidingInCombat = true;
    public double glidingShotBlindnessSeconds = 1.5;

    // Explosives (fractions of vanilla Hard-difficulty damage to players and mobs)
    public double endCrystalDamageFraction = 1.0 / 6.0;
    public double respawnAnchorDamageFraction = 1.0 / 5.0;
    public double tntMinecartDamageFraction = 1.0 / 3.0;
    public double tntDamageFraction = 1.0;
    public int crystalAnchorCooldownSeconds = 15;
    public int tntMinecartCooldownSeconds = 30;
    public int primedTntCap = 32;
    public int primedTntAreaSize = 16;
    public int tntMinecartCap = 8;
    public int tntMinecartAreaSize = 16;
    public int entityCramming = 8;

    // Stack sizes (need a restart to change)
    public int goldenAppleStackSize = 16;
    public int endCrystalStackSize = 1;
    public int respawnAnchorStackSize = 1;
}
