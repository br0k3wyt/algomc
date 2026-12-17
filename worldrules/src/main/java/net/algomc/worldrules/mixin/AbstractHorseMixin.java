package net.algomc.worldrules.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.algomc.worldrules.fabric.Horses;
import net.algomc.worldrules.fabric.WorldRulesMod;
import net.algomc.worldrules.logic.HorseSpeed;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractHorse.class)
public abstract class AbstractHorseMixin {
    /** Foal stats: (parent A + parent B + low, middle or top of the range) / 3 instead of vanilla's spread roll. */
    @WrapMethod(method = "createOffspringAttribute")
    private static double algomc$classicOffspring(double parentA, double parentB, double min, double max, RandomSource random, Operation<Double> original) {
        if (!WorldRulesMod.cfg().horseClassicBreeding) return original.call(parentA, parentB, min, max, random);
        return HorseSpeed.offspring(parentA, parentB, min, max, random.nextInt(3));
    }

    /** The foal's hidden stride stat follows the same formula. */
    @Inject(method = "setOffspringAttributes", at = @At("TAIL"))
    private void algomc$strideOffspring(AgeableMob partner, AbstractHorse baby, CallbackInfo ci) {
        if (partner instanceof AbstractHorse other) Horses.inheritStride((AbstractHorse) (Object) this, other, baby);
    }
}
