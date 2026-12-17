package net.algomc.worldrules.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.algomc.worldrules.fabric.RailSpeed;
import net.algomc.worldrules.fabric.WorldRulesMod;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.entity.vehicle.minecart.NewMinecartBehavior;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(NewMinecartBehavior.class)
public abstract class NewMinecartBehaviorMixin {
    /** Powered rails push as usual up to vanilla speed; above it, each one adds only a little, so fast carts build up gradually. */
    @WrapMethod(method = "calculateBoostTrackSpeed")
    private Vec3 algomc$gentleBoost(Vec3 delta, BlockPos pos, BlockState state, Operation<Vec3> original) {
        Vec3 out = original.call(delta, pos, state);
        if (!RailSpeed.enabled()) return out;
        double vanilla = WorldRulesMod.cfg().railDefaultSpeedBps / 20.0;
        double in = delta.length(), len = out.length();
        if (len <= in || len <= vanilla || len < 1e-6) return out;
        double floor = Math.max(in, Math.min(len, vanilla));
        double limited = Math.min(len, floor + WorldRulesMod.cfg().railBoostAboveVanillaBpsPerTick / 20.0);
        return out.scale(limited / len);
    }
}
