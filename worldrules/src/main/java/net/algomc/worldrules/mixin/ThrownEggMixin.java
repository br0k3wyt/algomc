package net.algomc.worldrules.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.algomc.worldrules.fabric.WorldRulesMod;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEgg;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Thrown eggs never hatch. */
@Mixin(ThrownEgg.class)
public abstract class ThrownEggMixin {
    @ModifyExpressionValue(method = "onHit", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/RandomSource;nextInt(I)I", ordinal = 0))
    private int algomc$neverHatch(int roll) {
        return WorldRulesMod.cfg().eggsNeverHatch ? 1 : roll;
    }
}
