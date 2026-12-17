package net.algomc.worldrules.mixin;

import net.algomc.worldrules.fabric.RailSpeed;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractMinecart.class)
public abstract class AbstractMinecartMixin {
    @Unique private double algomc$cap = -1;
    @Unique private long algomc$capTick = Long.MIN_VALUE;

    /** Top speed comes from the block under the rail; dropping to a lower cap happens gradually. */
    @Inject(method = "getMaxSpeed", at = @At("RETURN"), cancellable = true)
    private void algomc$railSpeed(ServerLevel level, CallbackInfoReturnable<Double> cir) {
        AbstractMinecart self = (AbstractMinecart) (Object) this;
        if (!RailSpeed.enabled()) return;
        long now = level.getGameTime();
        if (now != algomc$capTick) {
            double target = RailSpeed.targetPerTick(self, level);
            algomc$cap = RailSpeed.smooth(algomc$cap, target);
            algomc$capTick = now;
        }
        cir.setReturnValue(algomc$cap);
    }
}
