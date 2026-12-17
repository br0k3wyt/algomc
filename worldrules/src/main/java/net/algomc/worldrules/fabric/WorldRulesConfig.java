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
    /** Fire Resistance stops burning; fire and hot floors deal this fraction of their damage. */
    public double fireResistanceFireDamageMultiplier = 0.5;
    /** With Fire Resistance I, lava hurts at most once per this many ticks (normal lava: every 10, so 20 = half as often). */
    public int fireResistanceLavaIntervalTicks = 20;
    /** With Fire Resistance II, lava hurts at most once per this many ticks (40 = a quarter as often). */
    public int fireResistanceIILavaIntervalTicks = 40;
    /** Enchanted golden apples and totems give Fire Resistance II. Needs a restart. */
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
    public int windChargeStackSize = 16;

    /** Foal stats (speed, jump, health, stride) = (parent A + parent B + low, middle or top of the range) / 3. Off: vanilla. */
    public boolean horseClassicBreeding = true;
    /** Hidden stride stat: extra speed (up to this fraction) after holding top speed for strideDelaySeconds, reached over strideRampSeconds. */
    public double horseMaxStride = 0.20;
    public double horseStrideDelaySeconds = 2.0;
    public double horseStrideRampSeconds = 3.0;
    /** Sugar cane while riding: Speed I for this long, then Slowness I for slownessBase + slownessPerCharge x charges used. */
    public boolean horseSugarCaneBoost = true;
    public int horseBoostSeconds = 15;
    public int horseBoostSlownessBaseSeconds = 5;
    public int horseBoostSlownessPerChargeSeconds = 2;
    public int horseBoostCharges = 5;
    public int horseBoostChargeRegenSeconds = 120;
    public double horseBoostCooldownSeconds = 2.0;
    /** Elytra durability (vanilla 432). */
    public int elytraDurability = 92;
    /** Off: natural horses use vanilla speeds. On: their speeds are skewed fast (horseTargetShare at horseTargetSpeedBps or more). */
    public boolean horseSpeedRolls = false;
    public double horseMinSpeedBps = 4.74;
    public double horseMaxSpeedBps = 14.23;
    public double horseTargetSpeedBps = 10.5;
    public double horseTargetShare = 0.7;
    /** Horses start at horseStartSpeedFraction of their top speed and ride up to it over horseRideUpSeconds of holding forward. */
    public boolean horseRideUp = true;
    public double horseStartSpeedFraction = 0.35;
    public double horseRideUpSeconds = 4.0;
    /** How fast the ride-up drains when you let go of forward. */
    public double horseSlowDownSeconds = 1.5;
    /** Share of a mace hit that goes into the victim's helmet durability instead of the player (0 = off). No helmet: full damage. */
    public double maceHelmetShare = 0.5;
    /**
     * Minecart top speed from the block under the rail (needs the minecart_improvements experiment on the world,
     * see initial-enabled-packs in server.properties). Copper loses speed as it oxidizes: scrape it with an axe or wax it.
     */
    public boolean railSpeedFromBlocks = true;
    public double railDefaultSpeedBps = 8;
    public double railCopperSpeedBps = 30;
    public double railExposedCopperSpeedBps = 22;
    public double railWeatheredCopperSpeedBps = 15;
    public double railOxidizedCopperSpeedBps = 10;
    /** Copper under the rail, or one block further down, counts. */
    public int railCopperDepth = 2;
    /** Chance per cart passing over a copper block that it ages one stage (waxed copper too: wax only stops natural aging). */
    public double railCopperWearChance = 0.004;
    /** Above vanilla speed, each powered rail adds at most this much (b/s per tick) instead of vanilla's 1.2. */
    public double railBoostAboveVanillaBpsPerTick = 0.3;
    /** How quickly a cart's top speed falls when it reaches slower track (blocks/s lost per tick). */
    public double railSlowdownBpsPerTick = 1.0;
    /** Action-bar speed (blocks/s) while riding a horse or minecart, or gliding. */
    public boolean speedometer = true;
    public int fireChargeStackSize = 16;
}
