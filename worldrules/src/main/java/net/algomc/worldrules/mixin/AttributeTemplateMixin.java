package net.algomc.worldrules.mixin;

import net.algomc.worldrules.fabric.WorldRulesMod;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Strength and Weakness change attack damage by a configurable amount per level (+1 / -1 by default). */
@Mixin(targets = "net.minecraft.world.effect.MobEffect$AttributeTemplate")
public abstract class AttributeTemplateMixin {
    @Shadow @Final private Identifier id;
    @Shadow @Final private AttributeModifier.Operation operation;

    @Inject(method = "create", at = @At("HEAD"), cancellable = true)
    private void algomc$strengthWeakness(int amplifier, CallbackInfoReturnable<AttributeModifier> cir) {
        if (WorldRulesMod.CONFIG == null) return;
        String path = id.getPath();
        if (path.equals("effect.strength")) {
            cir.setReturnValue(new AttributeModifier(id, WorldRulesMod.cfg().strengthDamagePerLevel * (amplifier + 1), operation));
        } else if (path.equals("effect.weakness")) {
            cir.setReturnValue(new AttributeModifier(id, WorldRulesMod.cfg().weaknessDamagePerLevel * (amplifier + 1), operation));
        }
    }
}
