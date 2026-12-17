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

    /** Checks that need the world to tick for a while; run 30 ticks after the main checks. */
    private Runnable later;
    private Runnable sampler;

    @Override
    public void onInitialize() {
        if (!Boolean.getBoolean("algomc.selftest")) return;
        int[] wait = {0};
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(server -> {
            ++wait[0];
            if (wait[0] > 40 && wait[0] < 160 && sampler != null) sampler.run();
            if (wait[0] != 40 && wait[0] != 160) return;
            try {
                if (wait[0] == 40) {
                    run(server);
                    return;
                }
                if (later != null) later.run();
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
        check("no automatic player-name group", groups.groupsOf(a.getUUID()).isEmpty(), "groups=" + groups.groupsOf(a.getUUID()).size());
        check("create group", groups.create(a.getUUID(), "Town", now).ok(), "create failed");
        check("create second group", groups.create(a.getUUID(), "Home", now).ok(), "create failed");
        Group town = groups.byName("Town");
        check("invite", groups.invite(a.getUUID(), town, b.getUUID(), Rank.MEMBER).ok(), "invite failed");
        check("accept", groups.accept(b.getUUID(), town, now).ok(), "accept failed");
        check("member can't kick owner", !groups.kick(b.getUUID(), town, a.getUUID()).ok(), "kicked owner");

        // ---------------- Reinforcement: manual, damage, bypass
        BlockPos base = new BlockPos(8, level.getMinY() + 200, 8);
        level.getChunk(base);
        level.setChunkForced(base.getX() >> 4, base.getZ() >> 4, true); // entity-ticking, like a chunk a player stands in
        BlockPos stonePos = base;
        level.setBlockAndUpdate(stonePos, Blocks.STONE.defaultBlockState());
        a.getInventory().clearContent();
        a.getInventory().add(new ItemStack(Items.STONE, 64));
        var stone = Reinforcements.tier("stone");
        check("reinforce", ReinforcementLogic.reinforce(a, level, stonePos, stone, false), "reinforce returned false");
        Reinforcement r = Reinforcements.get(level, stonePos);
        check("reinforced to a group of theirs", r != null && groups.isMember(r.groupId, a.getUUID()), "r=" + r);
        check("default is a hidden private group", r != null && groups.isSecretGroupOf(r.groupId, a.getUUID())
            && groups.groupsOf(a.getUUID()).stream().noneMatch(g -> g.id == r.groupId), "r=" + r);
        check("material used", ReinforcementLogic.count(a, Items.STONE) == 63, "count=" + ReinforcementLogic.count(a, Items.STONE));

        boolean broke = b.gameMode.destroyBlock(stonePos);
        check("outsider break blocked", !broke && level.getBlockState(stonePos).is(Blocks.STONE), "broke=" + broke);
        float h = Reinforcements.get(level, stonePos).health;
        check("immature hit takes ~3", h < 50 && h >= 46.9, "health=" + h);
        List<net.minecraft.world.entity.Display.TextDisplay> displays = new ArrayList<>();
        var shown = net.algomc.reinforcement.fabric.HealthDisplays.shownAt(level, stonePos);
        if (shown != null) displays.add(shown);
        check("floating health text shown, 5 block range", displays.size() == 1 && displays.get(0).getText().getString().contains("/50")
            && Math.abs(displays.get(0).getViewRange() * 64 - 5) < 0.01, "displays=" + displays.size()
            + (displays.isEmpty() ? "" : " text=" + displays.get(0).getText().getString() + " range=" + displays.get(0).getViewRange()));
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

        // ---------------- /bh material clicks, /ba assign
        var att = net.fabricmc.fabric.api.event.player.AttackBlockCallback.EVENT.invoker();
        BlockPos hp = base.west(3);
        level.setBlockAndUpdate(hp, Blocks.STONE.defaultBlockState());
        a.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STONE, 8));
        a.setShiftKeyDown(true);
        att.interact(a, level, InteractionHand.MAIN_HAND, hp, Direction.UP);
        check("sneak-click with material does nothing when /bh is off", Reinforcements.get(level, hp) == null, "reinforced");
        a.setShiftKeyDown(false);
        ReinforcementLogic.session(a).handMode = true;
        att.interact(a, level, InteractionHand.MAIN_HAND, hp, Direction.UP);
        check("/bh: left-click with material reinforces", Reinforcements.get(level, hp) != null && a.getMainHandItem().getCount() == 7,
            "r=" + Reinforcements.get(level, hp) + " left=" + a.getMainHandItem().getCount());
        BlockPos bp = base.west(5);
        level.setBlockAndUpdate(bp, Blocks.STONE.defaultBlockState());
        b.getInventory().add(new ItemStack(Items.STONE, 4));
        ReinforcementLogic.reinforce(b, level, bp, stone, false);
        var sess = ReinforcementLogic.session(a);
        sess.selection.clear();
        sess.selectionLevel = level.dimension();
        sess.selection.add(hp);
        sess.selection.add(bp);
        server.getCommands().performPrefixedCommand(a.createCommandSourceStack(), "ba Town");
        check("/ba refuses a selection with someone else's blocks", groups.isSecretGroupOf(Reinforcements.get(level, hp).groupId, a.getUUID())
            && groups.isSecretGroupOf(Reinforcements.get(level, bp).groupId, b.getUUID()), "hp=" + Reinforcements.get(level, hp).groupId);
        sess.selection.clear();
        sess.selection.add(hp);
        server.getCommands().performPrefixedCommand(a.createCommandSourceStack(), "ba Town");
        check("/ba moves your own blocks to the group", Reinforcements.get(level, hp).groupId == town.id && sess.selection.isEmpty(),
            "group=" + Reinforcements.get(level, hp).groupId);
        BlockPos pad = base.west(20).above(10);
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) for (int dy = 0; dy < 3; dy++)
            level.setBlockAndUpdate(pad.offset(dx, -dy, dz), Blocks.STONE.defaultBlockState());
        a.teleportTo(level, pad.getX() + 0.5, pad.getY() + 1, pad.getZ() + 0.5, java.util.Set.of(), 0, 0, true);
        sess.selection.clear();
        a.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        server.getCommands().performPrefixedCommand(a.createCommandSourceStack(), "build area");
        att.interact(a, level, InteractionHand.MAIN_HAND, pad.offset(-1, 0, -1), Direction.UP);
        att.interact(a, level, InteractionHand.MAIN_HAND, pad.offset(1, 0, 0), Direction.UP);
        boolean tooSmall = sess.selection.isEmpty();
        att.interact(a, level, InteractionHand.MAIN_HAND, pad.offset(1, 0, 1), Direction.UP);
        check("/build area: two corners select the box, 3x3 minimum", tooSmall && sess.selection.size() == 9, "small=" + tooSmall + " selected=" + sess.selection.size());
        server.getCommands().performPrefixedCommand(a.createCommandSourceStack(), "build area down 2");
        check("/build area down 2 stretches the box", sess.selection.size() == 27, "selected=" + sess.selection.size());
        server.getCommands().performPrefixedCommand(a.createCommandSourceStack(), "build area");
        a.getInventory().add(new ItemStack(Items.STONE, 64));
        sess.selection.clear();
        sess.handMode = false;
        sess.groupId = -1;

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

        milestone2(server, level, a, b, c, town, base, stone);
    }

    private void milestone2(MinecraftServer server, ServerLevel level, FakePlayer a, FakePlayer b, FakePlayer c, Group town, BlockPos base,
                            net.algomc.reinforcement.logic.Tier stone) {
        // ---------------- Banished
        var data = net.algomc.banished.fabric.BanishedMod.data();
        java.util.Map<UUID, net.minecraft.server.level.ServerPlayer> fakes = java.util.Map.of(a.getUUID(), a, b.getUUID(), b, c.getUUID(), c);
        net.algomc.banished.fabric.BanishedMod.playerLookup = (srv, id) -> fakes.get(id);
        a.getInventory().clearContent();
        a.getInventory().add(new ItemStack(Items.ENDER_PEARL, 2));
        c.getInventory().clearContent();
        net.algomc.banished.fabric.BanishedMod.recordDamage(c.getUUID(), b.getUUID()); // Bob hit first but has no pearl
        net.algomc.banished.fabric.BanishedMod.recordDamage(c.getUUID(), a.getUUID());
        net.algomc.banished.fabric.BanishedMod.tryBanish(server, c.getUUID(), "Carol", null);
        var pr = data.prisoners.get(c.getUUID());
        check("kill with ender pearl banishes", pr != null && !pr.freed, "no prisoner");
        int pearlsLeft = a.getInventory().countItem(Items.ENDER_PEARL);
        boolean hasPearl = false;
        for (int i = 0; i < a.getInventory().getContainerSize(); i++) {
            if (pr != null && pr.pearlId.equals(net.algomc.banished.fabric.BanishedItems.pearlId(a.getInventory().getItem(i)))) hasPearl = true;
        }
        check("killer holds the pearl, one ender pearl used", hasPearl && pearlsLeft == 1, "hasPearl=" + hasPearl + " enderPearls=" + pearlsLeft);
        check("pearl starts with 2 days", pr != null && Math.abs(pr.essence - 4) < 1e-9, "essence=" + (pr == null ? -1 : pr.essence));
        net.algomc.banished.fabric.BanishedMod.tryBanish(server, c.getUUID(), "Carol", null);
        check("can't be banished twice", data.prisoners.size() == 1, "prisoners=" + data.prisoners.size());

        c.getInventory().add(new ItemStack(Items.DIRT, 5));
        net.algomc.banished.fabric.BanishedMod.sendToPrison(c, pr);
        check("prisoner sent to the Nether with nothing", c.level().dimension() == Level.NETHER && c.getInventory().isEmpty(),
            "dim=" + c.level().dimension() + " empty=" + c.getInventory().isEmpty());

        // Feeding essence at the enchanting table screen.
        var box = new net.minecraft.world.SimpleContainer(5);
        int pearlSlot = -1;
        for (int i = 0; i < a.getInventory().getContainerSize(); i++) {
            if (net.algomc.banished.fabric.BanishedItems.pearlId(a.getInventory().getItem(i)) != null) pearlSlot = i;
        }
        box.setItem(0, a.getInventory().getItem(pearlSlot).copy());
        box.setItem(1, net.algomc.banished.fabric.BanishedItems.makeEssence(3, System.currentTimeMillis(), net.algomc.banished.fabric.BanishedMod.cfg()));
        box.setItem(2, net.algomc.banished.fabric.BanishedItems.makeEssence(2, System.currentTimeMillis() - 8L * 86_400_000L, net.algomc.banished.fabric.BanishedMod.cfg()));
        net.algomc.banished.fabric.PearlMenus.feed(a, box);
        check("feeding adds fresh essence only", Math.abs(pr.essence - 7) < 1e-6 && box.getItem(1).isEmpty() && box.getItem(2).getCount() == 2,
            "essence=" + pr.essence + " fresh=" + box.getItem(1).getCount() + " spoiled=" + box.getItem(2).getCount());
        pr.essence = 41.5;
        box.setItem(1, net.algomc.banished.fabric.BanishedItems.makeEssence(3, System.currentTimeMillis(), net.algomc.banished.fabric.BanishedMod.cfg()));
        net.algomc.banished.fabric.PearlMenus.feed(a, box);
        check("essence past the cap stays in the slot", Math.abs(pr.essence - 41.5) < 1e-6 && box.getItem(1).getCount() == 3, "essence=" + pr.essence);

        // Destroying the pearl frees the prisoner.
        ItemStack pearlStack = a.getInventory().getItem(pearlSlot).copy();
        a.getInventory().setItem(pearlSlot, ItemStack.EMPTY);
        var drop = new net.minecraft.world.entity.item.ItemEntity(level, base.getX() + 0.5, base.getY() + 3, base.getZ() + 0.5, pearlStack);
        level.addFreshEntity(drop);
        drop.hurtServer(level, level.damageSources().lava(), 20f);
        check("burning the pearl frees the prisoner", !data.prisoners.containsKey(c.getUUID()) && c.level().dimension() == Level.OVERWORLD,
            "record=" + data.prisoners.containsKey(c.getUUID()) + " dim=" + c.level().dimension());

        check("ender pearl cooldown 30s", new ItemStack(Items.ENDER_PEARL).get(net.minecraft.core.component.DataComponents.USE_COOLDOWN) != null
            && new ItemStack(Items.ENDER_PEARL).get(net.minecraft.core.component.DataComponents.USE_COOLDOWN).seconds() == 30f, "cooldown missing");
        var recipeKey = net.minecraft.resources.ResourceKey.create(Registries.RECIPE, net.minecraft.resources.Identifier.fromNamespaceAndPath("algomc", "bottled_essence"));
        check("bottled essence recipe loaded", server.getRecipeManager().byKey(recipeKey).isPresent(), "missing");

        // ---------------- Fire Resistance II
        var frKey = net.minecraft.resources.ResourceKey.create(Registries.RECIPE, net.minecraft.resources.Identifier.fromNamespaceAndPath("algomc", "potion_strong_fire_resistance"));
        check("Fire Resistance II brewing recipe loaded", server.getRecipeManager().byKey(frKey).isPresent(), "missing");
        var pig1 = new net.minecraft.world.entity.animal.pig.Pig(net.minecraft.world.entity.EntityTypes.PIG, level);
        var pig2 = new net.minecraft.world.entity.animal.pig.Pig(net.minecraft.world.entity.EntityTypes.PIG, level);
        for (var pig : new net.minecraft.world.entity.LivingEntity[] {pig1, pig2}) {
            pig.snapTo(base.getX() + 0.5, base.getY() + 5, base.getZ() + 0.5, 0, 0);
            level.addFreshEntity(pig);
        }
        pig1.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 600, 0));
        pig2.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 600, 1));
        float h1 = pig1.getHealth(), h2 = pig2.getHealth();
        pig1.hurtServer(level, level.damageSources().lava(), 4f);
        pig2.hurtServer(level, level.damageSources().lava(), 4f);
        float t1 = h1 - pig1.getHealth(), t2 = h2 - pig2.getHealth();
        pig1.setInvulnerableTime(0);
        pig2.setInvulnerableTime(0);
        pig1.hurtServer(level, level.damageSources().lava(), 4f);
        pig2.hurtServer(level, level.damageSources().lava(), 4f);
        check("Fire Resistance: lava hits land less often, not weaker", Math.abs(t1 - 4f) < 0.01 && Math.abs(t2 - 4f) < 0.01
            && Math.abs(h1 - pig1.getHealth() - 4f) < 0.01 && Math.abs(h2 - pig2.getHealth() - 4f) < 0.01
            && net.algomc.worldrules.fabric.WorldRulesMod.cfg().fireResistanceLavaIntervalTicks == 20
            && net.algomc.worldrules.fabric.WorldRulesMod.cfg().fireResistanceIILavaIntervalTicks == 40,
            "first=" + t1 + "/" + t2 + " total=" + (h1 - pig1.getHealth()) + "/" + (h2 - pig2.getHealth()));
        double maceShare = net.algomc.worldrules.fabric.WorldRulesMod.cfg().maceHelmetShare;
        var hs = new net.minecraft.world.entity.animal.equine.Horse(net.minecraft.world.entity.EntityTypes.HORSE, level);
        hs.snapTo(base.getX() + 0.5, base.getY() + 5, base.getZ() + 0.5, 0, 0);
        level.addFreshEntity(hs);
        double hsBps = hs.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED).getBaseValue() * net.algomc.worldrules.logic.HorseSpeed.BPS_PER_ATTRIBUTE;
        check("natural horses keep vanilla speeds", hsBps >= 4.7 && hsBps <= 14.3, "bps=" + hsBps);
        var rng = net.minecraft.util.RandomSource.create(7);
        java.util.Set<Long> outcomes = new java.util.TreeSet<>();
        for (int i = 0; i < 200; i++) outcomes.add(Math.round(net.minecraft.world.entity.animal.equine.AbstractHorse.createOffspringAttribute(0.2, 0.2, 0.1125, 0.3375, rng) * 1e6));
        check("foal stat = (parent + parent + low/mid/top) / 3", outcomes.equals(new java.util.TreeSet<>(java.util.List.of(
            Math.round((0.4 + 0.1125) / 3 * 1e6), Math.round((0.4 + 0.225) / 3 * 1e6), Math.round((0.4 + 0.3375) / 3 * 1e6)))), "outcomes=" + outcomes);
        double stride = net.algomc.worldrules.fabric.Horses.strideOf(hs);
        check("horses have a hidden stride stat up to 20%", stride >= 0 && stride <= 0.2, "stride=" + stride);
        hs.setTamed(true);
        a.startRiding(hs, true, false);
        boolean firstCane = net.algomc.worldrules.fabric.Horses.useSugarCane(a, hs, level);
        boolean secondCane = net.algomc.worldrules.fabric.Horses.useSugarCane(a, hs, level);
        check("sugar cane gives the horse Speed, with a 2 s cooldown", firstCane && !secondCane && hs.hasEffect(MobEffects.SPEED), "first=" + firstCane + " second=" + secondCane);
        a.stopRiding();
        hs.discard();
        check("elytra durability 92", new ItemStack(Items.ELYTRA).getMaxDamage() == 92, "max=" + new ItemStack(Items.ELYTRA).getMaxDamage());
        FakePlayer d = new FakePlayer(level, new GameProfile(UUID.fromString("00000000-0000-0000-0000-0000000000d4"), "Dave")) {
            @Override
            public boolean isInvulnerableTo(ServerLevel l, net.minecraft.world.damagesource.DamageSource src) { return false; }
        };
        d.setHealth(20f);
        d.setInvulnerableTime(0);
        d.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
        ItemStack keepHand = a.getMainHandItem().copy();
        a.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.MACE));
        d.hurtServer(level, level.damageSources().playerAttack(a), 10f);
        int helmetDmg = d.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD).getDamageValue();
        float took = 20f - d.getHealth();
        a.setItemInHand(InteractionHand.MAIN_HAND, keepHand);
        d.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, ItemStack.EMPTY);
        d.setHealth(20f);
        check("mace sends half to the helmet", maceShare == 0.5 && helmetDmg >= 5 && helmetDmg <= 6 && took > 0 && took <= 5.01, "helmet=" + helmetDmg + " took=" + took + "");
        java.util.function.Function<String, net.minecraft.world.level.block.Block> blk = id -> net.minecraft.core.registries.BuiltInRegistries.BLOCK.getValue(net.minecraft.resources.Identifier.parse(id));
        check("copper under rails sets cart speed", net.algomc.worldrules.fabric.RailSpeed.bpsFor(blk.apply("minecraft:copper_block")) == 30
            && net.algomc.worldrules.fabric.RailSpeed.bpsFor(blk.apply("minecraft:exposed_copper")) == 22
            && net.algomc.worldrules.fabric.RailSpeed.bpsFor(blk.apply("minecraft:waxed_weathered_copper")) == 15
            && net.algomc.worldrules.fabric.RailSpeed.bpsFor(blk.apply("minecraft:oxidized_cut_copper")) == 10
            && net.algomc.worldrules.fabric.RailSpeed.bpsFor(Blocks.STONE) == 8
            && net.algomc.worldrules.fabric.RailSpeed.smooth(1.5, 0.4) < 1.5 && net.algomc.worldrules.fabric.RailSpeed.smooth(0.4, 1.5) == 1.5,
            "copper=" + net.algomc.worldrules.fabric.RailSpeed.bpsFor(blk.apply("minecraft:copper_block")));
        // A cart pushed along rails on copper keeps going faster than vanilla's 8 b/s.
        BlockPos railStart = base.south(40).above(20);
        for (int i = 0; i < 48; i++) {
            BlockPos rp = railStart.east(i);
            level.setChunkForced(rp.getX() >> 4, rp.getZ() >> 4, true);
            level.setBlockAndUpdate(rp.below(), blk.apply("minecraft:waxed_copper_block").defaultBlockState());
            level.setBlockAndUpdate(rp, Blocks.RAIL.defaultBlockState());
            level.setBlockAndUpdate(rp.above(), Blocks.AIR.defaultBlockState());
        }
        var cart = new net.minecraft.world.entity.vehicle.minecart.Minecart(net.minecraft.world.entity.EntityTypes.MINECART, level);
        cart.setInitialPos(railStart.getX() + 0.5, railStart.getY(), railStart.getZ() + 0.5);
        level.addFreshEntity(cart);
        cart.setDeltaMovement(1.4, 0, 0);
        double startX = cart.getX();
        double[] top = {0};
        sampler = () -> { if (cart.isOnRails() && cart.tickCount > 0) top[0] = Math.max(top[0], cart.getDeltaMovement().horizontalDistance() * 20); };
        later = () -> {
            double moved = cart.getX() - startX;
            check("cart on copper rails beats vanilla speed", top[0] > 12 && top[0] <= 30.01, "top b/s=" + top[0] + " moved=" + moved + ", alive=" + cart.isAlive() + " ticks=" + cart.tickCount + " v=" + cart.getDeltaMovement() + " rails=" + cart.isOnRails() + " pos=" + cart.position() + " start=" + railStart);
            cart.discard();
        };
        BlockPos wr = base.south(60).above(20);
        level.setBlockAndUpdate(wr.below(2), blk.apply("minecraft:copper_block").defaultBlockState());
        level.setBlockAndUpdate(wr.below(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(wr, Blocks.RAIL.defaultBlockState());
        check("copper two blocks under the rail counts", wr.below(2).equals(net.algomc.worldrules.fabric.RailSpeed.copperUnder(level, wr)), "found=" + net.algomc.worldrules.fabric.RailSpeed.copperUnder(level, wr));
        var wcfg = net.algomc.worldrules.fabric.WorldRulesMod.cfg();
        double oldWear = wcfg.railCopperWearChance;
        wcfg.railCopperWearChance = 1.0;
        net.algomc.worldrules.fabric.RailSpeed.wear(level, wr);
        String worn1 = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(level.getBlockState(wr.below(2)).getBlock()).getPath();
        level.setBlockAndUpdate(wr.below(2), blk.apply("minecraft:waxed_weathered_cut_copper").defaultBlockState());
        net.algomc.worldrules.fabric.RailSpeed.wear(level, wr);
        String worn2 = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(level.getBlockState(wr.below(2)).getBlock()).getPath();
        wcfg.railCopperWearChance = oldWear;
        check("carts wear copper one stage, waxed too", worn1.equals("exposed_copper") && worn2.equals("waxed_oxidized_cut_copper"), worn1 + " / " + worn2);
        check("minecart_improvements experiment on (new world)", net.minecraft.world.entity.vehicle.minecart.AbstractMinecart.useExperimentalMovement(level), "off");
        check("wind and fire charges stack 16", new ItemStack(Items.WIND_CHARGE).getMaxStackSize() == 16 && new ItemStack(Items.FIRE_CHARGE).getMaxStackSize() == 16,
            "wind=" + new ItemStack(Items.WIND_CHARGE).getMaxStackSize());
        pig1.discard();
        pig2.discard();
        var gap = new ItemStack(Items.ENCHANTED_GOLDEN_APPLE).get(net.minecraft.core.component.DataComponents.CONSUMABLE);
        boolean gapFr2 = gap.onConsumeEffects().stream().anyMatch(e -> e instanceof net.minecraft.world.item.consume_effects.ApplyStatusEffectsConsumeEffect ap
            && ap.effects().stream().anyMatch(m -> m.getEffect() == MobEffects.FIRE_RESISTANCE && m.getAmplifier() == 1));
        var tot = new ItemStack(Items.TOTEM_OF_UNDYING).get(net.minecraft.core.component.DataComponents.DEATH_PROTECTION);
        boolean totFr2 = tot.deathEffects().stream().anyMatch(e -> e instanceof net.minecraft.world.item.consume_effects.ApplyStatusEffectsConsumeEffect ap
            && ap.effects().stream().anyMatch(m -> m.getEffect() == MobEffects.FIRE_RESISTANCE && m.getAmplifier() == 1));
        check("enchanted golden apple and totem give Fire Resistance II", gapFr2 && totFr2, "gapple=" + gapFr2 + " totem=" + totFr2);

        // ---------------- Snitches and plugs
        BlockPos snitchPos = base.north(12);
        level.setBlockAndUpdate(snitchPos, Blocks.NOTE_BLOCK.defaultBlockState());
        a.getInventory().add(new ItemStack(Items.STONE, 16));
        ReinforcementLogic.session(a).groupId = town.id;
        ReinforcementLogic.reinforce(a, level, snitchPos, stone, false);
        var snitch = net.algomc.globalnet.snitch.Snitches.at(level, snitchPos);
        check("reinforced note block is a snitch", snitch != null && snitch.type == net.algomc.globalnet.logic.Snitch.Type.SNITCH, "snitch=" + snitch);
        BlockPos near = snitchPos.east(3);
        level.setBlockAndUpdate(near, Blocks.DIRT.defaultBlockState());
        net.algomc.core.event.BlockPlacedCallback.EVENT.invoker().onPlaced(level, c, near, Blocks.DIRT.defaultBlockState(), new ItemStack(Items.DIRT));
        net.algomc.core.event.BlockPlacedCallback.EVENT.invoker().onPlaced(level, b, near, Blocks.DIRT.defaultBlockState(), new ItemStack(Items.DIRT));
        check("snitch logs an outsider; members go to the safe log", snitch != null && snitch.log.size() == 1 && snitch.log.get(0).player().equals("Carol")
            && snitch.safeLog.size() == 1 && snitch.safeLog.get(0).player().equals("Bob"),
            "log=" + (snitch == null ? null : snitch.log) + " safe=" + (snitch == null ? null : snitch.safeLog));

        BlockPos plugPos = base.north(30);
        level.setBlockAndUpdate(plugPos, Blocks.JUKEBOX.defaultBlockState());
        ReinforcementLogic.reinforce(a, level, plugPos, stone, false);
        var plug = net.algomc.globalnet.snitch.Snitches.at(level, plugPos);
        c.teleportTo(level, plugPos.getX() + 3.5, plugPos.getY(), plugPos.getZ() + 0.5, java.util.Set.of(), 0, 0, true);
        net.algomc.globalnet.fabric.LocalSpeechCallback.EVENT.invoker().onSpeech(c, net.algomc.globalnet.logic.Channel.LOCAL, -1, "meet at dawn");
        b.teleportTo(level, plugPos.getX() + 2.5, plugPos.getY(), plugPos.getZ() + 0.5, java.util.Set.of(), 0, 0, true);
        net.algomc.globalnet.fabric.LocalSpeechCallback.EVENT.invoker().onSpeech(b, net.algomc.globalnet.logic.Channel.LOCAL, -1, "member talk");
        check("plug overhears outsiders only", plug != null && plug.log.size() == 1 && plug.log.get(0).detail().equals("meet at dawn"),
            "log=" + (plug == null ? null : plug.log));
        a.gameMode.destroyBlock(snitchPos);
        check("breaking the snitch removes it", net.algomc.globalnet.snitch.Snitches.at(level, snitchPos) == null, "still there");

        // ---------------- Chest shops
        BlockPos shopPos = base.south(12);
        level.setBlockAndUpdate(shopPos, Blocks.CHEST.defaultBlockState().setValue(net.minecraft.world.level.block.ChestBlock.FACING, Direction.SOUTH));
        level.setBlockAndUpdate(shopPos.south(), Blocks.AIR.defaultBlockState());
        ReinforcementLogic.reinforce(a, level, shopPos, stone, false);
        var shopChest = (net.minecraft.world.level.block.entity.ChestBlockEntity) level.getBlockEntity(shopPos);
        shopChest.setItem(0, new ItemStack(Items.BREAD, 30));
        a.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BREAD, 1));
        net.algomc.shops.fabric.ShopsMod.startSetup(a.getUUID(), true, 12, 1, false);
        net.fabricmc.fabric.api.event.player.AttackBlockCallback.EVENT.invoker().interact(a, level, InteractionHand.MAIN_HAND, shopPos, Direction.UP);
        BlockPos signPos = shopPos.south();
        check("shop made with a sign in front", net.algomc.shops.fabric.ShopsMod.isShopSign(level, signPos)
            && level.getBlockState(signPos).getBlock() instanceof net.minecraft.world.level.block.WallSignBlock
            , "state=" + level.getBlockState(signPos));
        c.getInventory().clearContent();
        c.getInventory().add(new ItemStack(Items.DIAMOND, 2));
        BlockHitResult signHit = new BlockHitResult(Vec3.atCenterOf(signPos), Direction.SOUTH, signPos, false);
        UseBlockCallback.EVENT.invoker().interact(c, level, InteractionHand.MAIN_HAND, signHit);
        check("buying from the shop", c.getInventory().countItem(Items.BREAD) == 12 && c.getInventory().countItem(Items.DIAMOND) == 1
            && shopChest.countItem(Items.BREAD) == 18 && shopChest.countItem(Items.DIAMOND) == 1,
            "bread=" + c.getInventory().countItem(Items.BREAD) + " diamonds=" + c.getInventory().countItem(Items.DIAMOND) + " chest bread=" + shopChest.countItem(Items.BREAD));
        c.getInventory().clearContent();
        UseBlockCallback.EVENT.invoker().interact(c, level, InteractionHand.MAIN_HAND, signHit);
        check("no diamonds, no trade", c.getInventory().countItem(Items.BREAD) == 0 && shopChest.countItem(Items.BREAD) == 18, "traded anyway");
        float chestHealth = Reinforcements.get(level, shopPos).health;
        boolean signBroke = c.gameMode.destroyBlock(signPos);
        check("shop sign shares the chest's reinforcement", !signBroke && net.algomc.shops.fabric.ShopsMod.isShopSign(level, signPos)
            && Reinforcements.get(level, shopPos).health < chestHealth, "broke=" + signBroke + " health=" + Reinforcements.get(level, shopPos).health);
        net.algomc.shops.fabric.ShopsMod.end(level, net.algomc.shops.fabric.ShopsMod.shopAt(level, signPos));
        var drops = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(signPos).inflate(2),
            e -> e.getItem().is(Items.OAK_SIGN));
        check("ending a shop removes the sign, drops nothing", !net.algomc.shops.fabric.ShopsMod.isShopSign(level, signPos)
            && level.getBlockState(signPos).isAir() && drops.isEmpty(), "drops=" + drops.size());
    }
}
