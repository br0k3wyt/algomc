package net.algomc.reinforcement.fabric;

import java.util.ArrayList;
import java.util.List;
import net.algomc.reinforcement.logic.DamageModel;
import net.algomc.reinforcement.logic.Tier;

public final class ReinforcementConfig {
    private static final List<String> OVERWORLD = List.of("minecraft:overworld");
    private static final List<String> NETHER = List.of("minecraft:the_nether");

    public List<Tier> tiers = new ArrayList<>(List.of(
        new Tier("stone", "Stone", "minecraft:stone", 50, 0.5, OVERWORLD),
        new Tier("copper", "Copper", "minecraft:copper_ingot", 150, 2, OVERWORLD),
        new Tier("iron", "Iron", "minecraft:iron_ingot", 300, 4, OVERWORLD),
        new Tier("diamond", "Diamond", "minecraft:diamond", 1000, 8, OVERWORLD),
        new Tier("netherite_scrap", "Netherite scrap", "minecraft:netherite_scrap", 2000, 24, OVERWORLD),
        new Tier("nether_brick", "Nether brick", "minecraft:nether_brick", 50, 0.5, NETHER),
        new Tier("gold", "Gold", "minecraft:gold_ingot", 500, 4, NETHER),
        new Tier("gilded_blackstone", "Gilded blackstone", "minecraft:gilded_blackstone", 1000, 8, NETHER)
    ));

    /** Damage per break on a brand-new reinforcement; falls linearly to 1 when it has matured. */
    public double immatureDamageMultiplier = 3.0;

    /** Points an explosion takes off each reinforced block it reaches (before the inactivity multiplier). */
    public double explosionDamage = 4.0;
    /** How long the floating health text stays over a block after it's hit (0 = off). */
    public int healthDisplaySeconds = 3;
    /** Only players within this many blocks see the floating health text. */
    public double healthDisplayRange = 5;

    public DamageModel.DecaySettings decay = new DamageModel.DecaySettings();

    /** Most blocks a player can select at once in /build hand mode. */
    public int handModeMaxSelection = 1024;

    /** Blocks that can never be reinforced. */
    public List<String> unreinforceable = new ArrayList<>(List.of(
        "minecraft:bedrock", "minecraft:barrier", "minecraft:end_portal_frame", "minecraft:fire", "minecraft:soul_fire",
        "minecraft:tnt", "minecraft:light"
    ));

    /** Whether bypass is on for players who haven't toggled it. */
    public boolean bypassDefault = true;
}
