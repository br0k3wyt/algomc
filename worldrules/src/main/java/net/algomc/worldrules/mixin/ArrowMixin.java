package net.algomc.worldrules.mixin;

import java.util.function.Consumer;
import net.algomc.worldrules.fabric.HarmingArrows;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.item.alchemy.PotionContents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(Arrow.class)
public abstract class ArrowMixin {
    @Redirect(method = "doPostHurtEffects", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/item/alchemy/PotionContents;forEachEffect(Ljava/util/function/Consumer;F)V"))
    private void algomc$effects(PotionContents contents, Consumer<MobEffectInstance> apply, float scale, LivingEntity mob) {
        HarmingArrows.applyEffects((Arrow) (Object) this, mob, contents, apply, scale);
    }
}
