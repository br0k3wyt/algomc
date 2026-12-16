package net.algomc.reinforcement.mixin;

import java.util.List;
import net.algomc.reinforcement.fabric.ReinforcementLogic;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ServerExplosion;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Explosions take points off reinforced blocks instead of breaking them. */
@Mixin(ServerExplosion.class)
public abstract class ServerExplosionMixin {
    @Shadow @Final private ServerLevel level;

    @Inject(method = "interactWithBlocks", at = @At("HEAD"))
    private void algomc$reinforcements(List<BlockPos> targetBlocks, CallbackInfo ci) {
        targetBlocks.removeIf(pos -> !ReinforcementLogic.onExplosion(level, pos));
    }
}
