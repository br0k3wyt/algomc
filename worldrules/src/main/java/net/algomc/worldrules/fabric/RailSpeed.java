package net.algomc.worldrules.fabric;

import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Minecart top speed set by the block under the rail. Copper is fast and slows as it oxidizes, so fast lines need
 * scraping (axe) or waxing (honeycomb). Needs the minecart_improvements experiment, whose movement handles high speeds.
 */
public final class RailSpeed {
    private RailSpeed() {}

    public static boolean enabled() {
        return WorldRulesMod.cfg().railSpeedFromBlocks;
    }

    /** Copper aging stage 0..3, or -1 if the block isn't copper. */
    public static int copperStage(Block block) {
        String path = BuiltInRegistries.BLOCK.getKey(block).getPath().toLowerCase(Locale.ROOT);
        String p = path.startsWith("waxed_") ? path.substring(6) : path;
        int stage = 0;
        String[] pre = {"exposed_", "weathered_", "oxidized_"};
        for (int i = 0; i < pre.length; i++) {
            if (p.startsWith(pre[i])) {
                stage = i + 1;
                p = p.substring(pre[i].length());
            }
        }
        // Full copper blocks only (not doors, bars, lanterns...).
        return switch (p) {
            case "copper_block", "copper", "cut_copper", "chiseled_copper", "copper_grate", "copper_bulb" -> stage;
            default -> -1;
        };
    }

    /** Blocks per second for a block under the rail. */
    public static double bpsFor(Block block) {
        var c = WorldRulesMod.cfg();
        return switch (copperStage(block)) {
            case 0 -> c.railCopperSpeedBps;
            case 1 -> c.railExposedCopperSpeedBps;
            case 2 -> c.railWeatheredCopperSpeedBps;
            case 3 -> c.railOxidizedCopperSpeedBps;
            default -> c.railDefaultSpeedBps;
        };
    }

    /** The copper block that drives this rail: right under it, or up to railCopperDepth blocks down. Null if none. */
    public static BlockPos copperUnder(ServerLevel level, BlockPos rail) {
        int depth = Math.max(1, WorldRulesMod.cfg().railCopperDepth);
        for (int i = 1; i <= depth; i++) {
            BlockPos b = rail.below(i);
            if (copperStage(level.getBlockState(b).getBlock()) >= 0) return b;
        }
        return null;
    }

    public static double targetPerTick(AbstractMinecart cart, ServerLevel level) {
        double bps = WorldRulesMod.cfg().railDefaultSpeedBps;
        if (cart.isOnRails()) {
            BlockPos copper = copperUnder(level, cart.getCurrentBlockPosOrRailBelow());
            if (copper != null) bps = bpsFor(level.getBlockState(copper).getBlock());
        }
        if (cart.isInWater()) bps *= 0.5;
        return bps / 20.0;
    }

    /** A cart rolled onto a new rail: maybe age the copper under it one stage (wax only stops natural aging). */
    public static void wear(ServerLevel level, BlockPos rail) {
        double chance = WorldRulesMod.cfg().railCopperWearChance;
        if (chance <= 0 || level.getRandom().nextDouble() >= chance) return;
        BlockPos pos = copperUnder(level, rail);
        if (pos == null) return;
        BlockState state = level.getBlockState(pos);
        int stage = copperStage(state.getBlock());
        if (stage < 0 || stage >= 3) return;
        String path = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
        boolean waxed = path.startsWith("waxed_");
        String base = waxed ? path.substring(6) : path;
        for (String pre : new String[] {"exposed_", "weathered_", "oxidized_"}) if (base.startsWith(pre)) base = base.substring(pre.length());
        if (base.equals("copper_block")) base = "copper";
        String next = (waxed ? "waxed_" : "") + new String[] {"exposed_", "weathered_", "oxidized_"}[stage] + base;
        Block nb = BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(next));
        if (nb == null || nb == Blocks.AIR) return;
        level.setBlockAndUpdate(pos, nb.withPropertiesOf(state));
    }

    /** Raising the cap is instant; lowering it eases down so a cart leaving copper brakes over a short distance. */
    public static double smooth(double current, double target) {
        if (current < 0 || target >= current) return target;
        double step = WorldRulesMod.cfg().railSlowdownBpsPerTick / 20.0;
        return Math.max(target, current - step);
    }
}
