package net.algomc.core.mixin;

import net.algomc.core.event.BlockPlacedCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BlockItem.class)
public abstract class BlockItemMixin {
    @Inject(method = "place(Lnet/minecraft/world/item/context/BlockPlaceContext;)Lnet/minecraft/world/InteractionResult;", at = @At("RETURN"))
    private void algomc$afterPlace(BlockPlaceContext ctx, CallbackInfoReturnable<InteractionResult> cir) {
        if (cir.getReturnValue() != InteractionResult.SUCCESS) {
            return;
        }
        if (ctx.getLevel() instanceof ServerLevel level && ctx.getPlayer() instanceof ServerPlayer player) {
            // BlockPlaceContext may have been replaced by updatePlacementContext; the clicked pos of the original
            // context is still where the block went for every vanilla BlockItem except the few that redirect.
            BlockPos pos = ctx.getClickedPos();
            ItemStack stack = ctx.getItemInHand();
            BlockPlacedCallback.EVENT.invoker().onPlaced(level, player, pos, level.getBlockState(pos), stack);
        }
    }
}
