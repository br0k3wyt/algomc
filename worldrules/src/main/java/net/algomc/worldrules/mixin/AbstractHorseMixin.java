package net.algomc.worldrules.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.algomc.worldrules.fabric.WorldRulesMod;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(AbstractHorse.class)
public abstract class AbstractHorseMixin {
    /** Foal stats (speed, jump, health): the vanilla inheritance roll is made several times and the best one kept. */
    @WrapMethod(method = "createOffspringAttribute")
    private static double algomc$bestOfRolls(double parentA, double parentB, double min, double max, RandomSource random, Operation<Double> original) {
        int rolls = Math.max(1, WorldRulesMod.cfg().horseBreedingRolls);
        double best = original.call(parentA, parentB, min, max, random);
        for (int i = 1; i < rolls; i++) best = Math.max(best, original.call(parentA, parentB, min, max, random));
        return best;
    }
}
