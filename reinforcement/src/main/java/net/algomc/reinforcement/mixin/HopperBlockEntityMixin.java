package net.algomc.reinforcement.mixin;

import net.algomc.reinforcement.fabric.Reinforcements;
import net.algomc.reinforcement.logic.Reinforcement;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.Hopper;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Hoppers (and hopper minecarts) can't pull from a reinforced container unless the hopper is reinforced
 * to the same group. Hooked at the start of suckInItems so Fabric's transfer API fallback can't bypass it.
 */
@Mixin(HopperBlockEntity.class)
public abstract class HopperBlockEntityMixin {
    @Inject(method = "suckInItems", at = @At("HEAD"), cancellable = true)
    private static void algomc$ownership(Level level, Hopper hopper, CallbackInfoReturnable<Boolean> cir) {
        if (level.isClientSide()) return;
        BlockPos source = BlockPos.containing(hopper.getLevelX(), hopper.getLevelY() + 1.0, hopper.getLevelZ());
        Integer hopperGroup = null;
        if (hopper instanceof HopperBlockEntity be) {
            Reinforcement hr = Reinforcements.get(level, be.getBlockPos());
            hopperGroup = hr == null ? null : hr.groupId;
        }
        if (denied(level, source, hopperGroup)) {
            cir.setReturnValue(false);
            return;
        }
        BlockState state = level.getBlockState(source);
        if (state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE
            && denied(level, source.relative(ChestBlock.getConnectedDirection(state)), hopperGroup)) {
            cir.setReturnValue(false);
        }
    }

    private static boolean denied(Level level, BlockPos source, Integer hopperGroup) {
        Reinforcement src = Reinforcements.get(level, source);
        return src != null && (hopperGroup == null || hopperGroup != src.groupId);
    }
}
