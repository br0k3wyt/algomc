package net.algomc.worldrules.mixin;

import net.algomc.worldrules.fabric.HarmingArrows;
import net.algomc.worldrules.fabric.WorldRulesMod;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.phys.EntityHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractArrow.class)
public abstract class AbstractArrowMixin {
    /** Fully charged Harming arrows deal the Harming damage instead of their shot damage. */
    @ModifyVariable(method = "onHitEntity", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/Entity;hurtOrSimulate(Lnet/minecraft/world/damagesource/DamageSource;F)Z"), ordinal = 0)
    private int algomc$harmingDamage(int damage) {
        if ((Object) this instanceof Arrow arrow && arrow.isCritArrow()) {
            Double harming = HarmingArrows.chargedDamage(arrow);
            if (harming != null) return (int) Math.round(harming);
        }
        return damage;
    }

    /** Arrows ignore invulnerability frames. */
    @Inject(method = "onHitEntity", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/Entity;hurtOrSimulate(Lnet/minecraft/world/damagesource/DamageSource;F)Z"))
    private void algomc$noIframes(EntityHitResult hit, CallbackInfo ci) {
        if (WorldRulesMod.cfg().arrowsIgnoreInvulnerabilityFrames) {
            Entity e = hit.getEntity();
            e.setInvulnerableTime(0);
        }
    }

    @Inject(method = "onHitEntity", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/Entity;hurtOrSimulate(Lnet/minecraft/world/damagesource/DamageSource;F)Z", shift = At.Shift.AFTER))
    private void algomc$noIframesAfter(EntityHitResult hit, CallbackInfo ci) {
        if (WorldRulesMod.cfg().arrowsIgnoreInvulnerabilityFrames) {
            hit.getEntity().setInvulnerableTime(0);
        }
    }
}
