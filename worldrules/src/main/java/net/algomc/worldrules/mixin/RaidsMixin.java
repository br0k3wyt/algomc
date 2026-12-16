package net.algomc.worldrules.mixin;

import net.algomc.core.util.Msg;
import net.algomc.worldrules.fabric.WorldRulesMod;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.raid.Raid;
import net.minecraft.world.entity.raid.Raids;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Each player can trigger at most one raid per cooldown (48 h by default). */
@Mixin(Raids.class)
public abstract class RaidsMixin {
    @Inject(method = "createOrExtendRaid", at = @At("HEAD"), cancellable = true)
    private void algomc$raidLimit(ServerPlayer player, BlockPos pos, CallbackInfoReturnable<Raid> cir) {
        if (player.isSpectator()) return;
        Long left = WorldRulesMod.raidBlocked(player.getUUID());
        if (left != null) {
            player.sendSystemMessage(Msg.error("You can trigger another raid in " + WorldRulesMod.formatDuration(left) + "."));
            cir.setReturnValue(null);
        }
    }
}
