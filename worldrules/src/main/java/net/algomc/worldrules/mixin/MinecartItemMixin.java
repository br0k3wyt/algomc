package net.algomc.worldrules.mixin;

import net.algomc.worldrules.fabric.WorldRulesMod;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MinecartItem;
import net.minecraft.world.item.context.UseOnContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Placing a TNT minecart starts its own cooldown. */
@Mixin(MinecartItem.class)
public abstract class MinecartItemMixin {
    @Inject(method = "useOn", at = @At("RETURN"))
    private void algomc$cooldown(UseOnContext ctx, CallbackInfoReturnable<InteractionResult> cir) {
        if ((Object) this == Items.TNT_MINECART && cir.getReturnValue() instanceof InteractionResult.Success && ctx.getPlayer() instanceof ServerPlayer p) {
            WorldRulesMod.tntMinecartCooldown(p);
        }
    }
}
