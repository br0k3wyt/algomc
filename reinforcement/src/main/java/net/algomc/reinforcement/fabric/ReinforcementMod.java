package net.algomc.reinforcement.fabric;

import net.algomc.core.AlgoCore;
import net.algomc.core.config.ConfigHandle;
import net.algomc.core.config.ConfigManager;
import net.algomc.core.event.BlockPlacedCallback;
import net.algomc.core.util.Msg;
import net.algomc.order.fabric.Order;
import net.algomc.reinforcement.logic.Reinforcement;
import net.algomc.reinforcement.logic.Tier;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;

public final class ReinforcementMod implements ModInitializer {
    public static ConfigHandle<ReinforcementConfig> CONFIG;

    @Override
    public void onInitialize() {
        ReinforcementPermissions.init();
        CONFIG = ConfigManager.register("reinforcement", ReinforcementConfig.class, ReinforcementConfig::new);
        HealthDisplays.init();

        ServerLifecycleEvents.SERVER_STARTED.register(s -> Reinforcements.clear());
        AlgoCore.registerSaver(() -> {
            if (AlgoCore.server() != null) Reinforcements.saveAll();
        });
        ServerPlayConnectionEvents.DISCONNECT.register((h, s) -> ReinforcementLogic.forget(h.getPlayer().getUUID()));

        PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, be) -> {
            if (!(level instanceof ServerLevel sl) || !(player instanceof ServerPlayer sp)) return true;
            return ReinforcementLogic.onBreak(sp, sl, pos, state);
        });

        AttackBlockCallback.EVENT.register(ReinforcementMod::onAttack);
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (!(level instanceof ServerLevel sl) || !(player instanceof ServerPlayer sp) || hand != InteractionHand.MAIN_HAND && hand != InteractionHand.OFF_HAND) {
                return InteractionResult.PASS;
            }
            return onUse(sp, sl, hand, hit.getBlockPos());
        });

        BlockPlacedCallback.EVENT.register(ReinforcementMod::onPlaced);
        CommandRegistrationCallback.EVENT.register((d, r, e) -> BuildCommands.register(d));
    }

    private static InteractionResult onAttack(net.minecraft.world.entity.player.Player player, net.minecraft.world.level.Level level, InteractionHand hand, BlockPos pos, Direction dir) {
        if (!(level instanceof ServerLevel sl) || !(player instanceof ServerPlayer p) || p.isSpectator()) return InteractionResult.PASS;
        BuildSession s = ReinforcementLogic.session(p);
        ItemStack held = p.getMainHandItem();

        Reinforcement r = Reinforcements.get(sl, pos);
        if (s.handMode) {
            // Hand mode: empty hand selects blocks (or an area patch).
            if (held.isEmpty()) {
                if (s.cornerMode) BuildCommands.corner(p, sl, pos);
                else BuildCommands.toggleSelection(p, sl, pos);
                return InteractionResult.FAIL;
            }
            // Holding a material: left-click reinforces an unreinforced block; sneak-click also repairs your own.
            Tier tier = Reinforcements.tierForItem(held);
            if (tier != null && (r == null || p.isShiftKeyDown())) {
                if (ReinforcementLogic.inCombat.test(p.getUUID())) {
                    Msg.actionBar(p, Msg.error("You can't reinforce while in combat."));
                    return InteractionResult.PASS;
                }
                ReinforcementLogic.reinforce(p, sl, pos, tier, true);
                return InteractionResult.FAIL;
            }
        }

        if (p.isShiftKeyDown() && r == null) {
            Msg.actionBar(p, Msg.info("Not reinforced."));
            return InteractionResult.PASS;
        }

        if (r != null) Msg.actionBar(p, ReinforcementLogic.describe(p, r));
        return InteractionResult.PASS;
    }

    private static InteractionResult onUse(ServerPlayer p, ServerLevel level, InteractionHand hand, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        BuildSession s = ReinforcementLogic.session(p);
        if (s.infoMode && hand == InteractionHand.MAIN_HAND) {
            Reinforcement r = Reinforcements.get(level, pos);
            p.sendSystemMessage(r == null ? Msg.info("Not reinforced.") : ReinforcementLogic.describe(p, r));
        }
        String permission = protectedPermission(level, pos, state);
        if (permission == null) return InteractionResult.PASS;
        // Sneaking with an item in hand places against the block instead of opening it.
        if (p.isSecondaryUseActive() && !p.getItemInHand(hand).isEmpty()) return InteractionResult.PASS;
        if (p.isCreative()) return InteractionResult.PASS;

        if (!allowed(p, level, pos, permission)) {
            if (hand == InteractionHand.MAIN_HAND) Msg.actionBar(p, Msg.error("Locked: reinforced by another group."));
            return InteractionResult.FAIL;
        }
        if (state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
            BlockPos other = pos.relative(ChestBlock.getConnectedDirection(state));
            if (!allowed(p, level, other, permission)) {
                if (hand == InteractionHand.MAIN_HAND) Msg.actionBar(p, Msg.error("Locked: the other half is reinforced by another group."));
                return InteractionResult.FAIL;
            }
        }
        return InteractionResult.PASS;
    }

    private static boolean allowed(ServerPlayer p, ServerLevel level, BlockPos pos, String permission) {
        Reinforcement r = Reinforcements.get(level, pos);
        return r == null || Order.hasPermission(r.groupId, p.getUUID(), permission);
    }

    /** Which permission guards using this block, or null if using it is never restricted. */
    static String protectedPermission(ServerLevel level, BlockPos pos, BlockState state) {
        var block = state.getBlock();
        if (block instanceof DoorBlock || block instanceof TrapDoorBlock || block instanceof FenceGateBlock) {
            return ReinforcementPermissions.DOORS.id();
        }
        BlockEntity be = level.getBlockEntity(pos);
        if (be instanceof Container || be instanceof MenuProvider || block instanceof ChestBlock) {
            return ReinforcementPermissions.CONTAINERS.id();
        }
        return null;
    }

    private static void onPlaced(ServerLevel level, ServerPlayer p, BlockPos pos, BlockState state, ItemStack stack) {
        // A leftover record means the old block vanished without a break event (fluids, physics); drop it.
        Reinforcement stale = Reinforcements.get(level, pos);
        if (stale != null) Reinforcements.remove(level, pos);

        BuildSession s = ReinforcementLogic.session(p);
        if (!s.buildMode) return;
        Tier tier = s.tierId == null ? null : Reinforcements.tier(s.tierId);
        if (tier == null) {
            s.buildMode = false;
            p.sendSystemMessage(Msg.error("Build mode turned off: choose a material with /build material <material>."));
            return;
        }
        if (!ReinforcementLogic.reinforce(p, level, pos, tier, false)) {
            var item = Reinforcements.item(tier);
            if (item != null && ReinforcementLogic.count(p, item) == 0 && !p.isCreative()) {
                s.buildMode = false;
                p.sendSystemMessage(Msg.error("Out of " + tier.name + ". Build mode turned off."));
            }
        } else {
            var item = Reinforcements.item(tier);
            int left = item == null ? 0 : ReinforcementLogic.count(p, item);
            Msg.actionBar(p, Msg.ok("Reinforced (" + tier.name + "), " + left + " left"));
        }
    }
}
