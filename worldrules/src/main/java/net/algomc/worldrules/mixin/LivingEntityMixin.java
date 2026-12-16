package net.algomc.worldrules.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.algomc.worldrules.fabric.ArmorPiercing;
import net.algomc.worldrules.fabric.WorldRulesMod;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {
    /** Mobs drop no experience. Players still drop theirs. */
    @org.spongepowered.asm.mixin.injection.Inject(method = "dropExperience", at = @At("HEAD"), cancellable = true)
    private void algomc$noMobXp(ServerLevel level, net.minecraft.world.entity.Entity killer, org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        if (WorldRulesMod.cfg().mobsDropNoXp && !((Object) this instanceof net.minecraft.world.entity.player.Player)) ci.cancel();
    }

    /** Armor piercing from Piercing and Impaling. */
    @ModifyArg(method = "getDamageAfterArmorAbsorb", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/damagesource/CombatRules;getDamageAfterAbsorb(Lnet/minecraft/world/entity/LivingEntity;FLnet/minecraft/world/damagesource/DamageSource;FF)F"), index = 3)
    private float algomc$armorPiercing(LivingEntity self, float damage, DamageSource source, float armor, float toughness) {
        double ignored = ArmorPiercing.ignoredFraction(self, source);
        return ignored <= 0 ? armor : (float) (armor * (1.0 - Math.min(1.0, ignored)));
    }

    /** Fire Resistance only stops burning; other fire damage still applies (reduced below). */
    @WrapOperation(method = "hurtServer", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/LivingEntity;hasEffect(Lnet/minecraft/core/Holder;)Z"))
    private boolean algomc$fireResistance(LivingEntity self, Holder<MobEffect> effect, Operation<Boolean> original, @Local(argsOnly = true) DamageSource source) {
        boolean has = original.call(self, effect);
        if (effect == MobEffects.FIRE_RESISTANCE && has) {
            if (source.is(DamageTypes.ON_FIRE)) return true;
            // Fire Resistance II also makes you immune to lava.
            var inst = self.getEffect(MobEffects.FIRE_RESISTANCE);
            return source.is(DamageTypes.LAVA) && inst != null && inst.getAmplifier() >= 1;
        }
        return has;
    }

    @ModifyVariable(method = "hurtServer", at = @At("HEAD"), argsOnly = true)
    private float algomc$fireResistanceDamage(float damage, ServerLevel level, DamageSource source) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (source.is(DamageTypeTags.IS_FIRE) && !source.is(DamageTypes.ON_FIRE) && self.hasEffect(MobEffects.FIRE_RESISTANCE)) {
            return (float) (damage * WorldRulesMod.cfg().fireResistanceFireDamageMultiplier);
        }
        return damage;
    }

    private static void unused(CombatRules r) {}
}
