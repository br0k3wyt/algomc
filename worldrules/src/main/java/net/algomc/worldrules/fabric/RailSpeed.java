package net.algomc.worldrules.fabric;

import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.level.block.Block;

/**
 * Minecart top speed set by the block under the rail. Copper is fast and slows as it oxidizes, so fast lines need
 * scraping (axe) or waxing (honeycomb). Needs the minecart_improvements experiment, whose movement handles high speeds.
 */
public final class RailSpeed {
    private RailSpeed() {}

    public static boolean enabled() {
        return WorldRulesMod.cfg().railSpeedFromBlocks;
    }

    /** Blocks per second for the block under the rail. */
    public static double bpsFor(Block block) {
        var c = WorldRulesMod.cfg();
        String path = BuiltInRegistries.BLOCK.getKey(block).getPath().toLowerCase(Locale.ROOT);
        String p = path.startsWith("waxed_") ? path.substring(6) : path;
        if (!(p.equals("copper_block") || p.endsWith("_copper") || p.endsWith("cut_copper") || p.equals("copper"))) return c.railDefaultSpeedBps;
        if (p.startsWith("oxidized")) return c.railOxidizedCopperSpeedBps;
        if (p.startsWith("weathered")) return c.railWeatheredCopperSpeedBps;
        if (p.startsWith("exposed")) return c.railExposedCopperSpeedBps;
        return c.railCopperSpeedBps;
    }

    public static double targetPerTick(AbstractMinecart cart, ServerLevel level) {
        BlockPos rail = cart.getCurrentBlockPosOrRailBelow();
        double bps = cart.isOnRails() ? bpsFor(level.getBlockState(rail.below()).getBlock()) : WorldRulesMod.cfg().railDefaultSpeedBps;
        if (cart.isInWater()) bps *= 0.5;
        return bps / 20.0;
    }

    /** Raising the cap is instant; lowering it eases down so a cart leaving copper brakes over a short distance. */
    public static double smooth(double current, double target) {
        if (current < 0 || target >= current) return target;
        double step = WorldRulesMod.cfg().railSlowdownBpsPerTick / 20.0;
        return Math.max(target, current - step);
    }
}
