package net.algomc.worldrules.mixin;

import java.util.Optional;
import net.algomc.worldrules.fabric.WorldRulesMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.portal.PortalShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Nether portals can't be lit. */
@Mixin(PortalShape.class)
public abstract class PortalShapeMixin {
    @Inject(method = "findEmptyPortalShape", at = @At("HEAD"), cancellable = true)
    private static void algomc$noPortals(LevelAccessor level, BlockPos pos, Direction.Axis axis, CallbackInfoReturnable<Optional<PortalShape>> cir) {
        if (WorldRulesMod.CONFIG != null && WorldRulesMod.cfg().noPortals) cir.setReturnValue(Optional.empty());
    }
}
