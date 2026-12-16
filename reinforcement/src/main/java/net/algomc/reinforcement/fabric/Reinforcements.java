package net.algomc.reinforcement.fabric;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.algomc.core.AlgoCore;
import net.algomc.order.fabric.Order;
import net.algomc.order.logic.Group;
import net.algomc.reinforcement.logic.DamageModel;
import net.algomc.reinforcement.logic.Reinforcement;
import net.algomc.reinforcement.logic.ReinforcementStore;
import net.algomc.reinforcement.logic.Tier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

/** Static API over the per-dimension stores. Other mods use this to ask "is this block reinforced?". */
public final class Reinforcements {
    private static final Map<String, ReinforcementStore> STORES = new HashMap<>();

    private Reinforcements() {}

    public static ReinforcementConfig config() {
        return ReinforcementMod.CONFIG.get();
    }

    public static String dimension(Level level) {
        return level.dimension().identifier().toString();
    }

    static ReinforcementStore store(Level level) {
        return STORES.computeIfAbsent(dimension(level), d -> new ReinforcementStore(
            AlgoCore.dataDir().resolve("reinforcements").resolve(d.replace(':', '_'))));
    }

    static void saveAll() {
        long now = System.currentTimeMillis();
        for (ReinforcementStore s : STORES.values()) {
            s.save(now);
        }
    }

    static void clear() {
        STORES.clear();
    }

    /** Doors count as one block: both halves map to the lower half. */
    public static BlockPos canonical(Level level, BlockPos pos, BlockState state) {
        if (state.getBlock() instanceof DoorBlock && state.getValue(DoorBlock.HALF) == DoubleBlockHalf.UPPER) {
            return pos.below();
        }
        return pos;
    }

    public static Reinforcement get(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        BlockPos c = canonical(level, pos, state);
        long now = System.currentTimeMillis();
        Reinforcement r = store(level).get(c.getX(), c.getY(), c.getZ(), now);
        if (r != null && state.isAir()) {
            // The block vanished without a break we saw (falling, setblock, fluids): drop the leftover record.
            store(level).remove(c.getX(), c.getY(), c.getZ(), now);
            return null;
        }
        return r;
    }

    public static boolean isReinforced(Level level, BlockPos pos) {
        return get(level, pos) != null;
    }

    public static void put(Level level, BlockPos pos, Reinforcement r) {
        BlockPos c = canonical(level, pos, level.getBlockState(pos));
        store(level).put(c.getX(), c.getY(), c.getZ(), r, System.currentTimeMillis());
        ReinforcementEvents.ADDED.invoker().onChange(level, c, r);
    }

    public static Reinforcement remove(Level level, BlockPos pos) {
        BlockPos c = canonical(level, pos, level.getBlockState(pos));
        Reinforcement r = store(level).remove(c.getX(), c.getY(), c.getZ(), System.currentTimeMillis());
        if (r != null) ReinforcementEvents.REMOVED.invoker().onChange(level, c, r);
        return r;
    }

    public static void changed(Level level, BlockPos pos) {
        BlockPos c = canonical(level, pos, level.getBlockState(pos));
        store(level).markChanged(c.getX(), c.getZ(), System.currentTimeMillis());
    }

    public static boolean anyInChunk(Level level, int cx, int cz) {
        return store(level).anyInChunk(cx, cz, System.currentTimeMillis());
    }

    // ---------------------------------------------------------------- tiers

    public static Tier tier(String id) {
        for (Tier t : config().tiers) {
            if (t.id.equalsIgnoreCase(id)) return t;
        }
        return null;
    }

    /** Finds a tier by its id or its material item id ("iron", "iron_ingot", "minecraft:iron_ingot"). */
    public static Tier findTier(String text) {
        Tier t = tier(text);
        if (t != null) return t;
        String full = text.contains(":") ? text : "minecraft:" + text;
        for (Tier x : config().tiers) {
            if (x.item.equalsIgnoreCase(full)) return x;
        }
        return null;
    }

    public static Tier tierForItem(ItemStack stack) {
        if (stack.isEmpty()) return null;
        String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        for (Tier t : config().tiers) {
            if (t.item.equals(id)) return t;
        }
        return null;
    }

    public static Item item(Tier t) {
        Identifier id = Identifier.tryParse(t.item);
        return id == null ? null : BuiltInRegistries.ITEM.getValue(id);
    }

    // ---------------------------------------------------------------- rules

    public static double decayMultiplier(int groupId, long now) {
        Group g = Order.group(groupId);
        if (g == null) return config().decay.deletedMultiplier;
        return DamageModel.decayMultiplier(g.deleted, Order.groups().inactiveMillis(g, now), config().decay);
    }

    public static boolean can(UUID player, Reinforcement r, String permission) {
        return Order.hasPermission(r.groupId, player, permission);
    }

    public static boolean canReinforce(BlockState state) {
        if (state.isAir() || state.canBeReplaced() || !state.getFluidState().isEmpty() && state.getBlock().defaultBlockState().canBeReplaced()) {
            return false;
        }
        String id = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
        return !config().unreinforceable.contains(id);
    }
}
