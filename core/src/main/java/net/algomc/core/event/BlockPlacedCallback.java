package net.algomc.core.event;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

/** Fired on the server after a player successfully places a block from a BlockItem. */
public interface BlockPlacedCallback {
    Event<BlockPlacedCallback> EVENT = EventFactory.createArrayBacked(BlockPlacedCallback.class, listeners -> (level, player, pos, state, stack) -> {
        for (BlockPlacedCallback l : listeners) {
            l.onPlaced(level, player, pos, state, stack);
        }
    });

    void onPlaced(ServerLevel level, ServerPlayer player, BlockPos pos, BlockState state, ItemStack stackBeforeUse);
}
