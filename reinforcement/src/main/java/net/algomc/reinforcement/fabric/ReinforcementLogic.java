package net.algomc.reinforcement.fabric;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.algomc.core.util.Durations;
import net.algomc.core.util.Msg;
import net.algomc.order.fabric.Order;
import net.algomc.order.logic.Group;
import net.algomc.reinforcement.logic.DamageModel;
import net.algomc.reinforcement.logic.Reinforcement;
import net.algomc.reinforcement.logic.Tier;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** Player-facing reinforcement actions shared by events and commands. */
public final class ReinforcementLogic {
    private static final Map<UUID, BuildSession> SESSIONS = new HashMap<>();

    private ReinforcementLogic() {}

    public static BuildSession session(ServerPlayer p) {
        return SESSIONS.computeIfAbsent(p.getUUID(), u -> new BuildSession());
    }

    public static void forget(UUID player) {
        SESSIONS.remove(player);
    }

    public static boolean bypassOn(ServerPlayer p) {
        Boolean b = session(p).bypass;
        return b == null ? Reinforcements.config().bypassDefault : b;
    }

    /** The group a player reinforces to: their chosen group if still allowed, else their personal group. */
    public static Group targetGroup(ServerPlayer p) {
        BuildSession s = session(p);
        if (s.groupId >= 0) {
            Group g = Order.group(s.groupId);
            if (g != null && !g.deleted && Order.hasPermission(g.id, p.getUUID(), ReinforcementPermissions.REINFORCE.id())) {
                return g;
            }
            s.groupId = -1;
        }
        Group personal = Order.groups().personalGroup(p.getUUID());
        if (personal != null) return personal;
        // No group chosen: use the first group they can reinforce to.
        for (Group g : Order.groups().groupsOf(p.getUUID())) {
            if (!g.deleted && Order.hasPermission(g.id, p.getUUID(), ReinforcementPermissions.REINFORCE.id())) return g;
        }
        return null;
    }

    // ---------------------------------------------------------------- inventory helpers

    public static int count(ServerPlayer p, Item item) {
        Inventory inv = p.getInventory();
        int n = 0;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (s.is(item)) n += s.getCount();
        }
        return n;
    }

    public static boolean take(ServerPlayer p, Item item, int amount) {
        if (p.isCreative()) return true;
        if (count(p, item) < amount) return false;
        Inventory inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize() && amount > 0; i++) {
            ItemStack s = inv.getItem(i);
            if (s.is(item)) {
                int used = Math.min(amount, s.getCount());
                s.shrink(used);
                amount -= used;
            }
        }
        inv.setChanged();
        return true;
    }

    // ---------------------------------------------------------------- reinforcing

    /** Reinforces or repairs a block. Returns a message for the player; consumes one material on success. */
    public static boolean reinforce(ServerPlayer p, ServerLevel level, BlockPos pos, Tier tier, boolean feedback) {
        BlockState state = level.getBlockState(pos);
        if (!Reinforcements.canReinforce(state)) {
            if (feedback) Msg.actionBar(p, Msg.error("That block can't be reinforced."));
            return false;
        }
        String dim = Reinforcements.dimension(level);
        if (!tier.allowedIn(dim)) {
            if (feedback) Msg.actionBar(p, Msg.error(tier.name + " can't be used for reinforcement here."));
            return false;
        }
        Item item = Reinforcements.item(tier);
        if (item == null) {
            if (feedback) Msg.actionBar(p, Msg.error("Tier " + tier.id + " has an unknown item " + tier.item + "."));
            return false;
        }
        Group target = targetGroup(p);
        if (target == null) {
            if (feedback) Msg.actionBar(p, Msg.error("You're not in a group yet. Make one with /group create <name>."));
            return false;
        }
        long now = System.currentTimeMillis();
        Reinforcement existing = Reinforcements.get(level, pos);
        if (existing != null) {
            if (!Order.hasPermission(existing.groupId, p.getUUID(), ReinforcementPermissions.REINFORCE.id())) {
                if (feedback) Msg.actionBar(p, Msg.error("This block is reinforced by another group."));
                return false;
            }
            if (existing.tier.equals(tier.id) && existing.health >= tier.hits) {
                if (feedback) Msg.actionBar(p, Msg.info("Already fully reinforced with " + tier.name + "."));
                return false;
            }
        }
        if (!take(p, item, 1)) {
            if (feedback) Msg.actionBar(p, Msg.error("You need " + tier.name + " (" + tier.item + ") to reinforce."));
            return false;
        }
        if (existing != null && existing.tier.equals(tier.id)) {
            // Repairing by hand restores full health and restarts maturing.
            existing.health = tier.hits;
            existing.createdAt = now;
            existing.groupId = target.id == existing.groupId ? existing.groupId : existing.groupId;
            Reinforcements.changed(level, pos);
            if (feedback) Msg.actionBar(p, Msg.ok("Repaired to " + tier.hits + " (" + tier.name + "), maturing again."));
        } else {
            int groupId = existing != null ? existing.groupId : target.id;
            Reinforcements.put(level, pos, new Reinforcement(groupId, tier.id, tier.hits, now));
            if (feedback) Msg.actionBar(p, Msg.ok("Reinforced with " + tier.name + " for " + Order.group(groupId).name + "."));
        }
        level.playSound(null, pos, SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 0.3f, 1.6f);
        if (feedback) {
            Reinforcement now2 = Reinforcements.get(level, pos);
            if (now2 != null) HealthDisplays.show(level, pos, p, healthText(now2));
        }
        return true;
    }

    /** "42/50" in a colour that goes from green to red as the block weakens. */
    public static Component healthText(Reinforcement r) {
        Tier t = Reinforcements.tier(r.tier);
        int max = t == null ? Math.max(1, Math.round(r.health)) : t.hits;
        double frac = r.health / max;
        ChatFormatting color = frac > 0.66 ? ChatFormatting.GREEN : frac > 0.33 ? ChatFormatting.YELLOW : ChatFormatting.RED;
        return Component.literal(fmt(Math.ceil(r.health * 10) / 10) + "/" + max).withStyle(color);
    }

    /** How many more breaks this player needs right now. */
    public static int hitsLeft(Reinforcement r, long now) {
        Tier t = Reinforcements.tier(r.tier);
        if (t == null) return 1;
        double dmg = DamageModel.damagePerBreak(r, t, now, Reinforcements.decayMultiplier(r.groupId, now), Reinforcements.config().immatureDamageMultiplier);
        return dmg <= 0 ? Integer.MAX_VALUE : (int) Math.ceil(r.health / dmg - 1e-9);
    }

    // ---------------------------------------------------------------- info

    public static MutableComponent describe(ServerPlayer p, Reinforcement r) {
        Tier t = Reinforcements.tier(r.tier);
        long now = System.currentTimeMillis();
        boolean insider = Order.hasPermission(r.groupId, p.getUUID(), ReinforcementPermissions.INFO.id());
        String tierName = t == null ? r.tier : t.name;
        int max = t == null ? Math.round(r.health) : t.hits;
        MutableComponent c = Component.literal("Reinforced: " + tierName + " ").withStyle(ChatFormatting.GOLD);
        if (insider) {
            Group g = Order.group(r.groupId);
            c.append(Component.literal(fmt(r.health) + "/" + max).withStyle(ChatFormatting.WHITE));
            c.append(Component.literal(" | " + (g == null ? "?" : g.name)).withStyle(ChatFormatting.AQUA));
        } else {
            int pct = max <= 0 ? 0 : (int) Math.ceil(100.0 * r.health / max);
            c.append(Component.literal(pct + "%").withStyle(ChatFormatting.WHITE));
        }
        if (t != null) {
            long left = DamageModel.millisToMature(r, t, now);
            if (left > 0) c.append(Component.literal(" | matures in " + Durations.format(left)).withStyle(ChatFormatting.GRAY));
        }
        double decay = Reinforcements.decayMultiplier(r.groupId, now);
        if (decay > 1.0) c.append(Component.literal(" | decaying x" + fmt(decay)).withStyle(ChatFormatting.RED));
        return c;
    }

    static String fmt(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.format("%.1f", v);
    }

    // ---------------------------------------------------------------- breaking

    /**
     * Handles a player finishing a break on a block. Returns true if the block may break now.
     */
    public static boolean onBreak(ServerPlayer p, ServerLevel level, BlockPos pos, BlockState state) {
        Reinforcement r = Reinforcements.get(level, pos);
        if (r == null) return true;
        if (p.isCreative()) {
            Reinforcements.remove(level, pos);
            return true;
        }
        Tier t = Reinforcements.tier(r.tier);
        long now = System.currentTimeMillis();
        if (bypassOn(p) && Order.hasPermission(r.groupId, p.getUUID(), ReinforcementPermissions.BYPASS.id())) {
            Reinforcements.remove(level, pos);
            boolean returned = false;
            if (t != null && level.getRandom().nextDouble() < DamageModel.returnChance(r, t)) {
                Item item = Reinforcements.item(t);
                if (item != null) {
                    Block.popResource(level, pos, new ItemStack(item));
                    returned = true;
                }
            }
            Msg.actionBar(p, Msg.highlight("Bypass: removed the " + (t == null ? r.tier : t.name) + " reinforcement"
                + (returned ? ", material returned." : ", no material back.") + " (/build bypass to turn off)"));
            return true;
        }
        double decay = Reinforcements.decayMultiplier(r.groupId, now);
        double dmg = t == null ? r.health : DamageModel.damagePerBreak(r, t, now, decay, Reinforcements.config().immatureDamageMultiplier);
        r.health -= (float) dmg;
        if (r.health <= 0.0001f) {
            Reinforcements.remove(level, pos);
            return true;
        }
        Reinforcements.changed(level, pos);
        int left = hitsLeft(r, now);
        Msg.actionBar(p, describe(p, r).append(Component.literal(" | " + left + (left == 1 ? " hit" : " hits") + " left").withStyle(ChatFormatting.RED)));
        HealthDisplays.show(level, pos, p, healthText(r));
        level.playSound(null, pos, SoundEvents.ANVIL_LAND, SoundSource.BLOCKS, 0.15f, 1.8f);
        return false;
    }

    /** Explosion damage. Returns true if the block should now break. */
    public static boolean onExplosion(Level level, BlockPos pos) {
        Reinforcement r = Reinforcements.get(level, pos);
        if (r == null) return true;
        long now = System.currentTimeMillis();
        r.health -= (float) (Reinforcements.config().explosionDamage * Reinforcements.decayMultiplier(r.groupId, now));
        if (r.health <= 0.0001f) {
            Reinforcements.remove(level, pos);
            return true;
        }
        Reinforcements.changed(level, pos);
        if (level instanceof ServerLevel sl) HealthDisplays.show(sl, pos, null, healthText(r));
        return false;
    }
}
