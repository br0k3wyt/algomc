package net.algomc.worldrules.mixin;

import net.algomc.worldrules.fabric.WorldRulesMod;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.EndCrystalItem;
import net.minecraft.world.item.context.UseOnContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Placing an end crystal starts the shared crystal/anchor cooldown. */
@Mixin(EndCrystalItem.class)
public abstract class EndCrystalItemMixin {
    @Inject(method = "useOn", at = @At("RETURN"))
    private void algomc$cooldown(UseOnContext ctx, CallbackInfoReturnable<InteractionResult> cir) {
        if (cir.getReturnValue() instanceof InteractionResult.Success && ctx.getPlayer() instanceof ServerPlayer p) {
            WorldRulesMod.crystalAnchorCooldown(p);
        }
    }
}
