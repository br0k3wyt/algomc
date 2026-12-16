package net.algomc.reinforcement.mixin;

import net.algomc.reinforcement.fabric.Reinforcements;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Pistons can't push or pull reinforced blocks. */
@Mixin(PistonBaseBlock.class)
public abstract class PistonBaseBlockMixin {
    @Inject(method = "isPushable", at = @At("HEAD"), cancellable = true)
    private static void algomc$reinforced(BlockState state, Level level, BlockPos pos, Direction direction, boolean allowDestroyable,
                                          Direction connectionDirection, CallbackInfoReturnable<Boolean> cir) {
        if (!level.isClientSide() && !state.isAir() && Reinforcements.isReinforced(level, pos)) {
            cir.setReturnValue(false);
        }
    }
}
