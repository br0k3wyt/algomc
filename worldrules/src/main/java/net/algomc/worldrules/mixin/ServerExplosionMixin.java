package net.algomc.worldrules.mixin;

import net.algomc.worldrules.fabric.WorldRulesConfig;
import net.algomc.worldrules.fabric.WorldRulesMod;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.vehicle.minecart.MinecartTNT;
import net.minecraft.world.level.ServerExplosion;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Explosive damage to players and mobs is a fraction of vanilla, per explosive. Block damage is unchanged. */
@Mixin(ServerExplosion.class)
public abstract class ServerExplosionMixin {
    @Shadow @Final private @Nullable Entity source;
    @Shadow @Final private DamageSource damageSource;

    @ModifyArg(method = "hurtEntities", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/Entity;hurtServer(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/damagesource/DamageSource;F)Z"), index = 2)
    private float algomc$scale(float damage) {
        WorldRulesConfig c = WorldRulesMod.cfg();
        double f = 1.0;
        if (source instanceof EndCrystal) f = c.endCrystalDamageFraction;
        else if (source instanceof MinecartTNT) f = c.tntMinecartDamageFraction;
        else if (source instanceof PrimedTnt) f = c.tntDamageFraction;
        else if (damageSource.is(DamageTypes.BAD_RESPAWN_POINT)) f = c.respawnAnchorDamageFraction;
        return (float) (damage * f);
    }

    private static void unused(ServerLevel l) {}
}
