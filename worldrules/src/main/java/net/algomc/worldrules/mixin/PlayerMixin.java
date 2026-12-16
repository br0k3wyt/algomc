package net.algomc.worldrules.mixin;

import net.algomc.combat.fabric.CombatMod;
import net.algomc.worldrules.fabric.WorldRulesMod;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Gliders can't be used while combat tagged. */
@Mixin(Player.class)
public abstract class PlayerMixin {
    @Inject(method = "tryToStartFallFlying", at = @At("HEAD"), cancellable = true)
    private void algomc$noGlideInCombat(CallbackInfoReturnable<Boolean> cir) {
        Player self = (Player) (Object) this;
        if (!self.level().isClientSide() && WorldRulesMod.cfg().noGlidingInCombat && CombatMod.inCombat(self.getUUID())) {
            cir.setReturnValue(false);
        }
    }
}
