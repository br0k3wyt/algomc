package net.algomc.worldrules.fabric;

import java.nio.file.Path;
import java.util.Random;
import java.util.UUID;
import net.algomc.combat.fabric.CombatEvents;
import net.algomc.core.AlgoCore;
import net.algomc.core.config.ConfigHandle;
import net.algomc.core.config.ConfigManager;
import net.algomc.core.data.JsonFiles;
import net.algomc.core.event.BlockPlacedCallback;
import net.algomc.core.util.Durations;
import net.algomc.core.util.Msg;
import net.algomc.reinforcement.fabric.Reinforcements;
import net.algomc.worldrules.logic.SpawnPicker;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.item.v1.DefaultItemComponentEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.vehicle.minecart.MinecartTNT;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EnderChestBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

public final class WorldRulesMod implements ModInitializer {
    public static ConfigHandle<WorldRulesConfig> CONFIG;
    private static WorldData data = new WorldData();
    private static boolean dirty;
    private static int ticks;

    public static WorldRulesConfig cfg() {
        return CONFIG.get();
    }

    private static Path file() {
        return AlgoCore.dataDir().resolve("worldrules.json");
    }

    @Override
    public void onInitialize() {
        CONFIG = ConfigManager.register("worldrules", WorldRulesConfig.class, WorldRulesConfig::new);
        ClientItemFixes.init();
        Horses.init();
        net.algomc.reinforcement.fabric.ReinforcementLogic.inCombat = net.algomc.combat.fabric.CombatMod::inCombat;

        DefaultItemComponentEvents.MODIFY.register(ctx -> {
            WorldRulesConfig c = CONFIG.get();
            ctx.modify(Items.GOLDEN_APPLE, b -> b.set(DataComponents.MAX_STACK_SIZE, c.goldenAppleStackSize));
            ctx.modify(Items.END_CRYSTAL, b -> b.set(DataComponents.MAX_STACK_SIZE, c.endCrystalStackSize));
            ctx.modify(Items.RESPAWN_ANCHOR, b -> b.set(DataComponents.MAX_STACK_SIZE, c.respawnAnchorStackSize));
            ctx.modify(Items.ELYTRA, b -> b.set(DataComponents.MAX_DAMAGE, c.elytraDurability));
            ctx.modify(Items.WIND_CHARGE, b -> b.set(DataComponents.MAX_STACK_SIZE, c.windChargeStackSize));
            ctx.modify(Items.FIRE_CHARGE, b -> b.set(DataComponents.MAX_STACK_SIZE, c.fireChargeStackSize));
            if (c.gappleAndTotemFireResistanceII) {
                // Enchanted golden apples and totems give Fire Resistance II.
                var gapple = net.minecraft.world.item.component.Consumables.ENCHANTED_GOLDEN_APPLE;
                ctx.modify(Items.ENCHANTED_GOLDEN_APPLE, b -> b.set(DataComponents.CONSUMABLE, new net.minecraft.world.item.component.Consumable(
                    gapple.consumeSeconds(), gapple.animation(), gapple.sound(), gapple.hasConsumeParticles(), strongerFireResistance(gapple.onConsumeEffects()))));
                var totem = net.minecraft.world.item.component.DeathProtection.TOTEM_OF_UNDYING;
                ctx.modify(Items.TOTEM_OF_UNDYING, b -> b.set(DataComponents.DEATH_PROTECTION,
                    new net.minecraft.world.item.component.DeathProtection(strongerFireResistance(totem.deathEffects()))));
            }
        });

        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            data = JsonFiles.read(file(), WorldData.class, new WorldData());
            dirty = false;
            applyWorldSettings(server);
        });
        CONFIG.onLoad(c -> {
            if (AlgoCore.server() != null) AlgoCore.server().execute(() -> applyWorldSettings(AlgoCore.server()));
        });
        AlgoCore.registerSaver(() -> {
            if (AlgoCore.server() != null && dirty) {
                JsonFiles.write(file(), data);
                dirty = false;
            }
        });

        ServerPlayConnectionEvents.JOIN.register((h, s, server) -> {
            ServerPlayer p = h.getPlayer();
            if (!data.spawned.contains(p.getUUID())) {
                data.spawned.add(p.getUUID());
                dirty = true;
                server.execute(() -> randomSpawn(p, "Welcome. You start somewhere random in the world."));
            }
        });
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
            if (!alive && cfg().randomSpawnOnDeath && !skipRandomRespawn.test(newPlayer) && newPlayer.getRespawnConfig() == null && newPlayer.level().dimension() == Level.OVERWORLD) {
                randomSpawn(newPlayer, "You have no bed, so you wake up somewhere random.");
            }
        });

        UseItemCallback.EVENT.register((player, level, hand) -> {
            if (level.isClientSide() || !cfg().noGliderBoosting || !player.isFallFlying()) return InteractionResult.PASS;
            ItemStack stack = player.getItemInHand(hand);
            if (stack.is(Items.FIREWORK_ROCKET)) {
                if (player instanceof ServerPlayer sp) Msg.actionBar(sp, Msg.error("Gliders can't be boosted."));
                return InteractionResult.FAIL;
            }
            if (stack.is(Items.TRIDENT) && level instanceof ServerLevel sl
                && sl.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).get(Enchantments.RIPTIDE)
                    .map(h -> EnchantmentHelper.getItemEnchantmentLevel(h, stack) > 0).orElse(false)) {
                return InteractionResult.FAIL;
            }
            return InteractionResult.PASS;
        });

        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (!(level instanceof ServerLevel sl) || !(player instanceof ServerPlayer sp)) return InteractionResult.PASS;
            return onUseBlock(sp, sl, player.getItemInHand(hand), hit.getBlockPos());
        });

        BlockPlacedCallback.EVENT.register((level, player, pos, state, stack) -> {
            if (state.is(Blocks.RESPAWN_ANCHOR)) crystalAnchorCooldown(player);
        });

        ServerEntityEvents.ENTITY_LOAD.register(WorldRulesMod::onEntityLoad);

        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
            if (entity instanceof ServerPlayer p && p.isFallFlying() && source.getDirectEntity() instanceof Projectile && cfg().glidingShotBlindnessSeconds > 0) {
                p.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, (int) Math.round(cfg().glidingShotBlindnessSeconds * 20)));
            }
        });
        CombatEvents.TAGGED.register((attacker, victim) -> {
            if (!cfg().noGlidingInCombat) return;
            for (ServerPlayer p : new ServerPlayer[] {attacker, victim}) {
                if (p.isFallFlying()) {
                    p.stopFallFlying();
                    Msg.actionBar(p, Msg.error("You can't glide in combat."));
                }
            }
        });

        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (++ticks % 20 == 0) enforceBorder(server);
        });
    }

    private static java.util.List<net.minecraft.world.item.consume_effects.ConsumeEffect> strongerFireResistance(
            java.util.List<net.minecraft.world.item.consume_effects.ConsumeEffect> effects) {
        java.util.List<net.minecraft.world.item.consume_effects.ConsumeEffect> out = new java.util.ArrayList<>();
        for (var e : effects) {
            if (e instanceof net.minecraft.world.item.consume_effects.ApplyStatusEffectsConsumeEffect apply) {
                java.util.List<MobEffectInstance> list = new java.util.ArrayList<>();
                for (MobEffectInstance m : apply.effects()) {
                    list.add(m.getEffect() == MobEffects.FIRE_RESISTANCE && m.getAmplifier() < 1
                        ? new MobEffectInstance(MobEffects.FIRE_RESISTANCE, m.getDuration(), 1, m.isAmbient(), m.isVisible(), m.showIcon()) : m);
                }
                out.add(new net.minecraft.world.item.consume_effects.ApplyStatusEffectsConsumeEffect(list, apply.probability()));
            } else {
                out.add(e);
            }
        }
        return out;
    }

    // ---------------------------------------------------------------- settings

    private static void applyWorldSettings(MinecraftServer server) {
        WorldRulesConfig c = cfg();
        ServerLevel overworld = server.overworld();
        overworld.getGameRules().set(GameRules.MAX_ENTITY_CRAMMING, c.entityCramming, server);
        overworld.getWorldBorder().setCenter(0, 0);
        overworld.getWorldBorder().setSize(c.worldRadius * 2 + 64);
        ServerLevel nether = server.getLevel(Level.NETHER);
        if (nether != null) {
            nether.getWorldBorder().setCenter(0, 0);
            nether.getWorldBorder().setSize(c.netherRadius * 2 + 64);
        }
    }

    // ---------------------------------------------------------------- blocks and items

    private static InteractionResult onUseBlock(ServerPlayer p, ServerLevel level, ItemStack stack, BlockPos pos) {
        WorldRulesConfig c = cfg();
        BlockState clicked = level.getBlockState(pos);
        if (c.endClosed && stack.is(Items.ENDER_EYE) && clicked.is(Blocks.END_PORTAL_FRAME)) {
            Msg.actionBar(p, Msg.error("The End is closed."));
            return InteractionResult.FAIL;
        }
        if (c.noEnderChestsOrShulkers && !p.isCreative()) {
            if (stack.getItem() instanceof BlockItem bi && (bi.getBlock() instanceof EnderChestBlock || bi.getBlock() instanceof ShulkerBoxBlock)) {
                Msg.actionBar(p, Msg.error("Ender chests and shulker boxes are disabled on this server."));
                return InteractionResult.FAIL;
            }
            if ((clicked.getBlock() instanceof EnderChestBlock || clicked.getBlock() instanceof ShulkerBoxBlock) && !p.isSecondaryUseActive()) {
                Msg.actionBar(p, Msg.error("Ender chests and shulker boxes are disabled on this server."));
                return InteractionResult.FAIL;
            }
        }
        if ((stack.is(Items.END_CRYSTAL) || stack.is(Items.RESPAWN_ANCHOR)) && Reinforcements.isReinforced(level, pos)) {
            Msg.actionBar(p, Msg.error("End crystals and respawn anchors can't be placed on reinforced blocks."));
            return InteractionResult.FAIL;
        }
        return InteractionResult.PASS;
    }

    public static void crystalAnchorCooldown(ServerPlayer p) {
        int ticks = cfg().crystalAnchorCooldownSeconds * 20;
        if (ticks <= 0 || p.isCreative()) return;
        p.getCooldowns().addCooldown(new ItemStack(Items.END_CRYSTAL), ticks);
        p.getCooldowns().addCooldown(new ItemStack(Items.RESPAWN_ANCHOR), ticks);
    }

    public static void tntMinecartCooldown(ServerPlayer p) {
        int ticks = cfg().tntMinecartCooldownSeconds * 20;
        if (ticks <= 0 || p.isCreative()) return;
        p.getCooldowns().addCooldown(new ItemStack(Items.TNT_MINECART), ticks);
    }

    // ---------------------------------------------------------------- explosives

    private static void onEntityLoad(Entity entity, ServerLevel level) {
        WorldRulesConfig c = cfg();
        if (entity instanceof PrimedTnt) {
            double h = c.primedTntAreaSize / 2.0;
            AABB box = entity.getBoundingBox().inflate(h, h, h);
            if (level.getEntitiesOfClass(PrimedTnt.class, box, Entity::isAlive).size() > c.primedTntCap) {
                entity.discard();
            }
        } else if (entity instanceof MinecartTNT cart) {
            double h = c.tntMinecartAreaSize / 2.0;
            AABB column = new AABB(cart.getX() - h, level.getMinY(), cart.getZ() - h, cart.getX() + h, level.getMaxY() + 1, cart.getZ() + h);
            var carts = level.getEntitiesOfClass(MinecartTNT.class, column, Entity::isAlive);
            BlockPos here = cart.blockPosition();
            boolean shared = carts.stream().anyMatch(o -> o != cart && o.blockPosition().equals(here));
            if (carts.size() > c.tntMinecartCap || shared) {
                level.getServer().execute(() -> {
                    if (cart.isAlive()) {
                        cart.spawnAtLocation(level, new ItemStack(Items.TNT_MINECART));
                        cart.discard();
                    }
                });
            }
        }
    }

    // ---------------------------------------------------------------- raids

    /** Returns null if the player may start a raid now (and records it), else the time left. */
    public static Long raidBlocked(UUID player) {
        long now = System.currentTimeMillis();
        long cooldown = cfg().raidCooldownHours * 3_600_000L;
        Long last = data.lastRaid.get(player);
        if (last != null && now - last < cooldown) return cooldown - (now - last);
        data.lastRaid.put(player, now);
        dirty = true;
        return null;
    }

    public static String formatDuration(long millis) {
        return Durations.format(millis);
    }

    // ---------------------------------------------------------------- spawning and border

    private static final Random RANDOM = new Random();

    /** Other mods (Banished) can keep a player from being moved to a random overworld spot on respawn. */
    public static java.util.function.Predicate<ServerPlayer> skipRandomRespawn = p -> false;

    public static void randomSpawn(ServerPlayer p, String message) {
        MinecraftServer server = p.level().getServer();
        ServerLevel level = server.overworld();
        WorldRulesConfig c = cfg();
        for (int attempt = 0; attempt < c.spawnAttempts; attempt++) {
            SpawnPicker.Point pt = SpawnPicker.randomInDisc(RANDOM, Math.min(c.spawnRadius, c.worldRadius - 16));
            if (!SpawnPicker.farFromAll(pt, data.spawnPoints, c.spawnMinDistance)) continue;
            int cx = pt.x() >> 4, cz = pt.z() >> 4;
            boolean clear = true;
            int r = c.spawnReinforcementClearanceChunks;
            for (int dx = -r; dx <= r && clear; dx++) {
                for (int dz = -r; dz <= r && clear; dz++) {
                    if (Reinforcements.anyInChunk(level, cx + dx, cz + dz)) clear = false;
                }
            }
            if (!clear) continue;
            level.getChunk(cx, cz);
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, pt.x(), pt.z());
            BlockPos ground = new BlockPos(pt.x(), y - 1, pt.z());
            BlockState below = level.getBlockState(ground);
            if (!below.getFluidState().isEmpty() || below.is(net.minecraft.tags.BlockTags.LEAVES) || below.isAir() || y <= level.getMinY() + 1) continue;
            data.spawnPoints.add(new int[] {pt.x(), pt.z()});
            dirty = true;
            if (p.level() != level) {
                p.teleportTo(level, pt.x() + 0.5, y, pt.z() + 0.5, java.util.Set.of(), p.getYRot(), p.getXRot(), true);
            } else {
                p.teleportTo(pt.x() + 0.5, y, pt.z() + 0.5);
            }
            if (message != null) p.sendSystemMessage(Msg.info(message));
            return;
        }
        AlgoCore.LOG.warn("Could not find a random spawn for {} after {} attempts; using world spawn", p.getGameProfile().name(), c.spawnAttempts);
    }

    private static void enforceBorder(MinecraftServer server) {
        WorldRulesConfig c = cfg();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            double radius;
            if (p.level().dimension() == Level.OVERWORLD) radius = c.worldRadius;
            else if (p.level().dimension() == Level.NETHER) radius = c.netherRadius;
            else continue;
            double[] in = SpawnPicker.clampToCircle(p.getX(), p.getZ(), radius, 3);
            if (in == null) continue;
            if (p.isPassenger()) p.stopRiding();
            ServerLevel level = p.level();
            level.getChunk((int) Math.floor(in[0]) >> 4, (int) Math.floor(in[1]) >> 4);
            double y = Math.max(p.getY(), level.getHeight(Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(in[0]), (int) Math.floor(in[1])));
            if (p.level().dimension() == Level.NETHER) y = p.getY();
            p.teleportTo(in[0], y, in[1]);
            Msg.actionBar(p, Msg.error("You have reached the edge of the world."));
        }
    }
}
