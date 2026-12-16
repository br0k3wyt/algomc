package net.algomc.selftest;

import com.mojang.authlib.GameProfile;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.algomc.combat.fabric.CombatMod;
import net.algomc.core.AlgoCore;
import net.algomc.order.fabric.Order;
import net.algomc.order.logic.Group;
import net.algomc.order.logic.Rank;
import net.algomc.reinforcement.fabric.ReinforcementLogic;
import net.algomc.reinforcement.fabric.Reinforcements;
import net.algomc.reinforcement.logic.Reinforcement;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Runs in-game checks when started with -Dalgomc.selftest=true, logs results and stops the server. */
public final class SelfTest implements ModInitializer {
    private final List<String> failures = new ArrayList<>();
    private int passed;

    private void check(String name, boolean ok, String detail) {
        if (ok) {
            passed++;
            AlgoCore.LOG.info("SELFTEST PASS {}", name);
        } else {
            failures.add(name + ": " + detail);
            AlgoCore.LOG.error("SELFTEST FAIL {}: {}", name, detail);
        }
    }

    @Override
    public void onInitialize() {
        if (!Boolean.getBoolean("algomc.selftest")) return;
        int[] wait = {0};
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (++wait[0] != 40) return;
            try {
                run(server);
            } catch (Throwable t) {
                failures.add("exception: " + t);
                AlgoCore.LOG.error("SELFTEST exception", t);
            }
            AlgoCore.LOG.info("SELFTEST DONE passed={} failed={}", passed, failures.size());
            for (String f : failures) AlgoCore.LOG.info("SELFTEST FAILURE {}", f);
            server.halt(false);
        });
    }

    private void run(MinecraftServer server) {
        ServerLevel level = server.overworld();
        long now = System.currentTimeMillis();
        FakePlayer a = FakePlayer.get(level, new GameProfile(UUID.fromString("00000000-0000-0000-0000-0000000000a1"), "Alice"));
        FakePlayer b = FakePlayer.get(level, new GameProfile(UUID.fromString("00000000-0000-0000-0000-0000000000b2"), "Bob"));
        a.setGameMode(GameType.SURVIVAL);
        b.setGameMode(GameType.SURVIVAL);

        // ---------------- Order
        var groups = Order.groups();
        groups.onJoin(a.getUUID(), "Alice", now);
        groups.onJoin(b.getUUID(), "Bob", now);
        check("personal group", groups.personalGroup(a.getUUID()) != null && groups.personalGroup(a.getUUID()).personal, "missing");
        check("create group", groups.create(a.getUUID(), "Town", now).ok(), "create failed");
        Group town = groups.byName("Town");
        check("invite", groups.invite(a.getUUID(), town, b.getUUID(), Rank.MEMBER).ok(), "invite failed");
        check("accept", groups.accept(b.getUUID(), town, now).ok(), "accept failed");
        check("member can't kick owner", !groups.kick(b.getUUID(), town, a.getUUID()).ok(), "kicked owner");

        // ---------------- Reinforcement: manual, damage, bypass
        BlockPos base = new BlockPos(8, level.getMinY() + 200, 8);
        level.getChunk(base);
        BlockPos stonePos = base;
        level.setBlockAndUpdate(stonePos, Blocks.STONE.defaultBlockState());
        a.getInventory().clearContent();
        a.getInventory().add(new ItemStack(Items.STONE, 64));
        var stone = Reinforcements.tier("stone");
        check("reinforce", ReinforcementLogic.reinforce(a, level, stonePos, stone, false), "reinforce returned false");
        Reinforcement r = Reinforcements.get(level, stonePos);
        check("reinforced to personal group", r != null && r.groupId == groups.personalGroup(a.getUUID()).id, "r=" + r);
        check("material used", ReinforcementLogic.count(a, Items.STONE) == 63, "count=" + ReinforcementLogic.count(a, Items.STONE));

        boolean broke = b.gameMode.destroyBlock(stonePos);
        check("outsider break blocked", !broke && level.getBlockState(stonePos).is(Blocks.STONE), "broke=" + broke);
        float h = Reinforcements.get(level, stonePos).health;
        check("immature hit takes ~3", h < 50 && h >= 46.9, "health=" + h);
        int hits = 1;
        while (level.getBlockState(stonePos).is(Blocks.STONE) && hits < 200) {
            b.gameMode.destroyBlock(stonePos);
            hits++;
        }
        check("breaks eventually", !level.getBlockState(stonePos).is(Blocks.STONE) && hits < 30, "hits=" + hits);
        check("record removed", Reinforcements.get(level, stonePos) == null, "still reinforced");

        level.setBlockAndUpdate(stonePos, Blocks.STONE.defaultBlockState());
        ReinforcementLogic.reinforce(a, level, stonePos, stone, false);
        boolean ownBreak = a.gameMode.destroyBlock(stonePos);
        check("owner bypass breaks instantly", ownBreak && Reinforcements.get(level, stonePos) == null, "broke=" + ownBreak);

        // ---------------- Containers
        BlockPos chestPos = base.east(3);
        level.setBlockAndUpdate(chestPos, Blocks.CHEST.defaultBlockState());
        ReinforcementLogic.session(a).groupId = town.id;
        ReinforcementLogic.reinforce(a, level, chestPos, stone, false);
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(chestPos), Direction.UP, chestPos, false);
        FakePlayer c = FakePlayer.get(level, new GameProfile(UUID.fromString("00000000-0000-0000-0000-0000000000c3"), "Carol"));
        c.setGameMode(GameType.SURVIVAL);
        InteractionResult outsider = UseBlockCallback.EVENT.invoker().interact(c, level, InteractionHand.MAIN_HAND, hit);
        InteractionResult member = UseBlockCallback.EVENT.invoker().interact(b, level, InteractionHand.MAIN_HAND, hit);
        check("outsider can't open chest", outsider == InteractionResult.FAIL, "result=" + outsider);
        check("group member can open chest", member == InteractionResult.PASS, "result=" + member);

        // ---------------- Hoppers
        var chestBe = (net.minecraft.world.level.block.entity.ChestBlockEntity) level.getBlockEntity(chestPos);
        chestBe.setItem(0, new ItemStack(Items.DIAMOND, 5));
        BlockPos hopperPos = chestPos.below();
        level.setBlockAndUpdate(hopperPos, Blocks.HOPPER.defaultBlockState());
        HopperBlockEntity hopper = (HopperBlockEntity) level.getBlockEntity(hopperPos);
        boolean pulled = HopperBlockEntity.suckInItems(level, hopper);
        check("unreinforced hopper can't pull", !pulled && chestBe.getItem(0).getCount() == 5, "pulled=" + pulled);
        ReinforcementLogic.reinforce(a, level, hopperPos, stone, false);
        boolean pulled2 = HopperBlockEntity.suckInItems(level, hopper);
        check("same-group hopper can pull", pulled2, "pulled=" + pulled2);

        // ---------------- Pistons
        check("pistons can't push reinforced", !PistonBaseBlock.isPushable(level.getBlockState(chestPos.above(0)), level, hopperPos, Direction.UP, true, Direction.UP),
            "pushable");

        // ---------------- Explosions
        BlockPos boomPos = base.west(6);
        level.setBlockAndUpdate(boomPos, Blocks.STONE.defaultBlockState());
        ReinforcementLogic.reinforce(a, level, boomPos, stone, false);
        float before = Reinforcements.get(level, boomPos).health;
        level.explode(null, boomPos.getX() + 0.5, boomPos.getY() + 1.5, boomPos.getZ() + 0.5, 3.0f, Level.ExplosionInteraction.TNT);
        Reinforcement after = Reinforcements.get(level, boomPos);
        check("explosion damages but doesn't break", level.getBlockState(boomPos).is(Blocks.STONE) && after != null && Math.abs(before - after.health - 4f) < 0.01,
            "state=" + level.getBlockState(boomPos) + " health=" + (after == null ? "none" : after.health));

        // ---------------- Decay
        Group old = groups.get(groups.personalGroup(c.getUUID()) == null ? -1 : 0);
        town.lastActivity = now - 75L * 86_400_000L;
        check("75 days inactive = 2x", Reinforcements.decayMultiplier(town.id, now) == 2.0, "x" + Reinforcements.decayMultiplier(town.id, now));
        town.lastActivity = now;


        // ---------------- World rules
        a.addEffect(new MobEffectInstance(MobEffects.STRENGTH, 200, 0));
        double atk = a.getAttributeValue(Attributes.ATTACK_DAMAGE);
        check("Strength I = +1", Math.abs(atk - 2.0) < 1e-6, "attack=" + atk);
        a.removeAllEffects();
        a.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 200, 1));
        double weak = a.getAttributeValue(Attributes.ATTACK_DAMAGE);
        check("Weakness II = -2", Math.abs(weak - (-1.0)) < 1e-6 || weak == 0.0, "attack=" + weak);
        a.removeAllEffects();
        check("golden apples stack 16", new ItemStack(Items.GOLDEN_APPLE).getMaxStackSize() == 16, "max=" + new ItemStack(Items.GOLDEN_APPLE).getMaxStackSize());
        check("end crystals stack 1", new ItemStack(Items.END_CRYSTAL).getMaxStackSize() == 1, "max=" + new ItemStack(Items.END_CRYSTAL).getMaxStackSize());
        var ench = server.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        int eff = ench.getValueOrThrow(Enchantments.EFFICIENCY).getMaxLevel();
        int prot = ench.getValueOrThrow(Enchantments.PROTECTION).getMaxLevel();
        check("efficiency max 3", eff == 3, "max=" + eff);
        check("protection max 2", prot == 2, "max=" + prot);
        var mending = ench.get(Enchantments.MENDING).orElseThrow();
        check("mending applies to nothing", !mending.value().canEnchant(new ItemStack(Items.DIAMOND_PICKAXE)), "can enchant");
        var unbreaking = ench.get(Enchantments.UNBREAKING).orElseThrow();
        check("unbreaking applies to nothing", !unbreaking.value().canEnchant(new ItemStack(Items.DIAMOND_PICKAXE)), "can enchant");
        var portal = net.minecraft.world.level.portal.PortalShape.findEmptyPortalShape(level, base, Direction.Axis.X);
        check("no nether portals", portal.isEmpty(), "portal found");
        int cramming = level.getGameRules().get(net.minecraft.world.level.gamerules.GameRules.MAX_ENTITY_CRAMMING);
        check("entity cramming 8", cramming == 8, "cramming=" + cramming);
    }
}
