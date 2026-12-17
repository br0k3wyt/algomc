package net.algomc.banished.fabric;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import net.algomc.banished.logic.BanishedData;
import net.algomc.banished.logic.DamageLog;
import net.algomc.banished.logic.EssenceBank;
import net.algomc.banished.logic.PearlClock;
import net.algomc.banished.logic.PearlLocation;
import net.algomc.banished.logic.Prisoner;
import net.algomc.combat.fabric.CombatEvents;
import net.algomc.combat.fabric.LogoutCopies;
import net.algomc.core.AlgoCore;
import net.algomc.core.config.ConfigHandle;
import net.algomc.core.config.ConfigManager;
import net.algomc.core.data.JsonFiles;
import net.algomc.core.util.Msg;
import net.algomc.worldrules.fabric.WorldRulesMod;
import net.algomc.worldrules.logic.SpawnPicker;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.item.v1.DefaultItemComponentEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.UseCooldown;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.phys.AABB;

public final class BanishedMod implements ModInitializer {
    public static ConfigHandle<BanishedConfig> CONFIG;
    private static BanishedData data = new BanishedData();
    private static final DamageLog DAMAGE = new DamageLog();
    /** Pearl item entities on the ground, by pearl id. */
    private static final Map<UUID, ItemEntity> GROUND = new HashMap<>();
    /** Chunks kept loaded for dropped pearls ("dimension|x|z"). */
    private static Set<String> forcedChunks = new HashSet<>();
    private static final Random RANDOM = new Random();
    private static long lastClock;
    private static int ticks;

    public static BanishedConfig cfg() {
        return CONFIG.get();
    }

    public static BanishedData data() {
        return data;
    }

    private static Path file() {
        return AlgoCore.dataDir().resolve("banished.json");
    }

    private static Path forcedFile() {
        return AlgoCore.dataDir().resolve("banished-forced-chunks.json");
    }

    @Override
    public void onInitialize() {
        CONFIG = ConfigManager.register("banished", BanishedConfig.class, BanishedConfig::new);
        BanishedItems.register();
        int cooldown = CONFIG.get().enderPearlCooldownSeconds;
        DefaultItemComponentEvents.MODIFY.register(ctx -> ctx.modify(Items.ENDER_PEARL,
            b -> b.set(DataComponents.USE_COOLDOWN, new UseCooldown(Math.max(0.05f, cooldown)))));

        WorldRulesMod.skipRandomRespawn = p -> data.isImprisoned(p.getUUID());

        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            data = JsonFiles.read(file(), BanishedData.class, new BanishedData());
            forcedChunks = new HashSet<>(List.of(JsonFiles.read(forcedFile(), String[].class, new String[0])));
            GROUND.clear();
            lastClock = System.currentTimeMillis();
        });
        AlgoCore.registerSaver(BanishedMod::save);

        // Who hurt whom, for picking the pearl holder. Copies count as their player.
        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
            if (taken <= 0 || !(source.getEntity() instanceof ServerPlayer attacker)) return;
            UUID victim = entity instanceof ServerPlayer p ? p.getUUID() : LogoutCopies.ownerOf(entity);
            if (victim != null) DAMAGE.record(victim, attacker.getUUID(), System.currentTimeMillis());
        });
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (entity instanceof ServerPlayer p && !p.isCreative() && !p.isSpectator()) {
                tryBanish(p.level().getServer(), p.getUUID(), p.getGameProfile().name(), p);
            }
        });
        CombatEvents.COPY_KILLED.register((player, name, level, pos, source, drops) -> tryBanish(level.getServer(), player, name, null));

        ServerPlayerEvents.AFTER_RESPAWN.register((oldP, p, alive) -> {
            Prisoner pr = data.prisoners.get(p.getUUID());
            if (alive || pr == null || pr.freed) return;
            if (!pr.arrived || p.level().dimension() != Level.NETHER) sendToPrison(p, pr);
        });

        ServerPlayConnectionEvents.JOIN.register((h, s, server) -> server.execute(() -> onJoin(h.getPlayer())));
        ServerPlayConnectionEvents.DISCONNECT.register((h, server) -> {
            ServerPlayer p = h.getPlayer();
            Inventory inv = p.getInventory();
            for (int i = 0; i < inv.getContainerSize(); i++) {
                Prisoner pr = active(BanishedItems.pearlId(inv.getItem(i)));
                if (pr != null) holderSeen(pr, p);
            }
        });

        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof ItemEntity ie) {
                Prisoner pr = active(BanishedItems.pearlId(ie.getItem()));
                if (pr != null) GROUND.put(pr.pearlId, ie);
            }
        });
        ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
            if (!(entity instanceof ItemEntity ie)) return;
            UUID id = BanishedItems.pearlId(ie.getItem());
            if (id == null) return;
            if (GROUND.get(id) == ie) GROUND.remove(id);
            Entity.RemovalReason reason = ie.getRemovalReason();
            if (reason == null || !reason.shouldDestroy()) return;
            // Despawned, or fell into the void. (Pickups also discard the entity, but the pearl lives on in an inventory.)
            if (ie.getAge() >= 5999 || ie.getY() < level.getMinY() - 32) pearlDestroyed(ie.getItem());
        });

        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (!(player instanceof ServerPlayer p) || hand != InteractionHand.MAIN_HAND || !cfg().pearlScreenOnEnchantingTable) return InteractionResult.PASS;
            BlockState state = level.getBlockState(hit.getBlockPos());
            if (!state.is(Blocks.ENCHANTING_TABLE) || p.isSecondaryUseActive() && !p.getMainHandItem().isEmpty()) return InteractionResult.PASS;
            PearlMenus.openChooser(p, (ServerLevel) level, hit.getBlockPos(), state);
            return InteractionResult.SUCCESS;
        });

        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (++ticks % 20 != 0) return;
            tickClock(server);
            scanPearls(server);
            if (ticks % 200 == 0) {
                DAMAGE.prune(System.currentTimeMillis(), cfg().damageLogSeconds * 1000L);
                keepPrisonersInNether(server);
            }
        });

        CommandRegistrationCallback.EVENT.register((d, r, e) -> BanishedCommands.register(d));
    }

    static void save() {
        if (AlgoCore.server() == null) return;
        JsonFiles.write(file(), data);
        JsonFiles.write(forcedFile(), forcedChunks.toArray(new String[0]));
    }

    public static Prisoner active(UUID pearlId) {
        if (pearlId == null) return null;
        Prisoner p = data.byPearl(pearlId);
        return p == null || p.freed ? null : p;
    }

    // ---------------------------------------------------------------- banishing

    /** Finds an online player by id (the self-test adds its fake players here). */
    public static java.util.function.BiFunction<MinecraftServer, UUID, ServerPlayer> playerLookup = (server, id) -> server.getPlayerList().getPlayer(id);

    /** Records a real hit (also used by the self-test, whose fake players can't be hurt). */
    public static void recordDamage(UUID victim, UUID attacker) {
        DAMAGE.record(victim, attacker, System.currentTimeMillis());
    }

    /** A player (or their logout copy) died: banish them if a recent attacker carries an ender pearl. */
    public static void tryBanish(MinecraftServer server, UUID victim, String name, ServerPlayer victimPlayer) {
        long now = System.currentTimeMillis();
        List<UUID> attackers = DAMAGE.recentAttackers(victim, now, cfg().damageLogSeconds * 1000L);
        DAMAGE.clear(victim);
        if (data.isImprisoned(victim)) return;
        for (UUID a : attackers) {
            ServerPlayer killer = playerLookup.apply(server, a);
            if (killer == null || !killer.isAlive() || data.isImprisoned(a)) continue;
            int slot = findEnderPearl(killer.getInventory());
            if (slot < 0) continue;
            banish(server, victim, name, killer, slot, victimPlayer);
            return;
        }
    }

    private static int findEnderPearl(Inventory inv) {
        for (int i = 0; i < inv.getContainerSize(); i++) {
            if (inv.getItem(i).is(Items.ENDER_PEARL)) return i;
        }
        return -1;
    }

    private static void banish(MinecraftServer server, UUID victim, String name, ServerPlayer killer, int slot, ServerPlayer victimPlayer) {
        long now = System.currentTimeMillis();
        bankEssence(victim, now, false); // keep what they earned before being banished
        Prisoner p = new Prisoner();
        p.player = victim;
        p.name = name;
        p.pearlId = UUID.randomUUID();
        p.killer = killer.getUUID();
        p.killerName = killer.getGameProfile().name();
        p.banishedAt = now;
        p.essence = PearlClock.startEssence(cfg().clock());
        data.prisoners.put(victim, p);

        Inventory inv = killer.getInventory();
        ItemStack pearl = BanishedItems.makePearl(p, cfg().clock());
        inv.getItem(slot).shrink(1);
        if (inv.getItem(slot).isEmpty()) inv.setItem(slot, pearl);
        else if (!inv.add(pearl)) killer.spawnAtLocation(killer.level(), pearl);
        holderSeen(p, killer);
        save();

        killer.sendSystemMessage(Component.literal("You banished " + name + ". Their pearl is in your inventory.").withStyle(ChatFormatting.LIGHT_PURPLE));
        if (victimPlayer != null) {
            victimPlayer.sendSystemMessage(Component.literal("You were banished by " + p.killerName + ". You will wake up in the Nether.")
                .withStyle(ChatFormatting.DARK_PURPLE));
        }
        AlgoCore.LOG.info("{} banished {}", p.killerName, name);
    }

    /** Admin testing: banish yourself, as if killed by yourself, and keep your own pearl. */
    public static void banishSelf(ServerPlayer p) {
        long now = System.currentTimeMillis();
        bankEssence(p.getUUID(), now, false);
        Prisoner pr = new Prisoner();
        pr.player = p.getUUID();
        pr.name = p.getGameProfile().name();
        pr.pearlId = UUID.randomUUID();
        pr.killer = p.getUUID();
        pr.killerName = pr.name + " (self, test)";
        pr.banishedAt = now;
        pr.essence = PearlClock.startEssence(cfg().clock());
        data.prisoners.put(p.getUUID(), pr);
        sendToPrison(p, pr);
        ItemStack pearl = BanishedItems.makePearl(pr, cfg().clock());
        if (!p.getInventory().add(pearl)) p.spawnAtLocation(p.level(), pearl);
        holderSeen(pr, p);
        save();
        AlgoCore.LOG.info("{} banished themselves for testing", pr.name);
    }

    /** Puts a prisoner in the Nether: on their first arrival with an empty inventory. */
    public static void sendToPrison(ServerPlayer p, Prisoner pr) {
        MinecraftServer server = p.level().getServer();
        ServerLevel nether = server.getLevel(Level.NETHER);
        if (nether == null) {
            AlgoCore.LOG.error("No Nether level; can't imprison {}", pr.name);
            return;
        }
        if (!pr.arrived) {
            pr.arrived = true;
            pr.savedRespawn = encodeRespawn(p.getRespawnConfig());
            p.setRespawnPosition(null, false);
            p.getInventory().clearContent();
            p.sendSystemMessage(Component.literal("You were banished by " + pr.killerName + ". Type /banished to see your sentence.")
                .withStyle(ChatFormatting.DARK_PURPLE));
            save();
        }
        BlockPos spot = netherSpot(nether);
        p.teleportTo(nether, spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, Set.of(), p.getYRot(), p.getXRot(), true);
    }

    static BlockPos netherSpot(ServerLevel nether) {
        double radius = Math.min(cfg().netherArrivalRadius, WorldRulesMod.cfg().netherRadius - 32);
        for (int attempt = 0; attempt < 40; attempt++) {
            SpawnPicker.Point pt = SpawnPicker.randomInDisc(RANDOM, radius);
            nether.getChunk(pt.x() >> 4, pt.z() >> 4);
            for (int y = 32; y < 118; y++) {
                BlockPos pos = new BlockPos(pt.x(), y, pt.z());
                BlockState below = nether.getBlockState(pos.below());
                if (below.isFaceSturdy(nether, pos.below(), Direction.UP) && !below.is(Blocks.MAGMA_BLOCK) && !below.is(Blocks.BEDROCK)
                    && nether.getBlockState(pos).isAir() && nether.getBlockState(pos.above()).isAir()
                    && nether.getFluidState(pos).isEmpty() && nether.getFluidState(pos.below()).isEmpty()) {
                    return pos;
                }
            }
        }
        // Nothing found: make a small platform.
        SpawnPicker.Point pt = SpawnPicker.randomInDisc(RANDOM, radius);
        BlockPos base = new BlockPos(pt.x(), 70, pt.z());
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                nether.setBlockAndUpdate(base.offset(dx, -1, dz), Blocks.NETHERRACK.defaultBlockState());
                nether.setBlockAndUpdate(base.offset(dx, 0, dz), Blocks.AIR.defaultBlockState());
                nether.setBlockAndUpdate(base.offset(dx, 1, dz), Blocks.AIR.defaultBlockState());
            }
        }
        return base;
    }

    private static void onJoin(ServerPlayer p) {
        Prisoner pr = data.prisoners.get(p.getUUID());
        if (pr == null) return;
        if (pr.freed) {
            finishFreeing(p, pr, "You were freed while you were away.");
            return;
        }
        // Banished while logged out (their copy was killed): the combat mod kills them on join, so they arrive on respawn.
        if (p.isAlive() && (!pr.arrived || p.level().dimension() != Level.NETHER)) sendToPrison(p, pr);
    }

    private static void keepPrisonersInNether(MinecraftServer server) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            Prisoner pr = data.prisoners.get(p.getUUID());
            if (pr != null && !pr.freed && pr.arrived && p.isAlive() && !p.isCreative() && !p.isSpectator()
                && p.level().dimension() != Level.NETHER) {
                sendToPrison(p, pr);
            }
        }
    }

    // ---------------------------------------------------------------- freeing

    /** A pearl item was destroyed (fire, lava, cactus, void, despawn, world border). */
    public static void pearlDestroyed(ItemStack stack) {
        Prisoner pr = active(BanishedItems.pearlId(stack));
        if (pr != null) free(pr, "Your pearl was destroyed. You are free.");
    }

    public static void free(Prisoner pr, String message) {
        MinecraftServer server = AlgoCore.server();
        if (server == null || pr.freed) return;
        pr.freed = true;
        ItemEntity ground = GROUND.remove(pr.pearlId);
        if (ground != null && ground.isAlive()) ground.discard();
        for (ServerPlayer holder : server.getPlayerList().getPlayers()) removePearlFrom(holder.getInventory(), pr.pearlId);
        // Everyone hears a wither spawn; nobody is told who.
        server.overworld().globalLevelEvent(LevelEvent.SOUND_WITHER_BOSS_SPAWN, BlockPos.ZERO, 0);
        ServerPlayer p = playerLookup.apply(server, pr.player);
        if (p != null) {
            finishFreeing(p, pr, message);
        } else {
            save();
        }
        AlgoCore.LOG.info("{} was freed ({})", pr.name, message);
    }

    private static void finishFreeing(ServerPlayer p, Prisoner pr, String message) {
        p.sendSystemMessage(Msg.ok(message));
        data.prisoners.remove(pr.player);
        bankEssence(pr.player, System.currentTimeMillis(), true);
        if (p.level().dimension() == Level.NETHER) {
            // Nether items never leave the Nether.
            p.getInventory().dropAll();
        }
        ServerPlayer.RespawnConfig saved = decodeRespawn(pr.savedRespawn);
        p.setRespawnPosition(saved, false);
        if (p.isAlive()) WorldRulesMod.randomSpawn(p, null);
        save();
    }

    private static void removePearlFrom(Container c, UUID pearlId) {
        for (int i = 0; i < c.getContainerSize(); i++) {
            if (pearlId.equals(BanishedItems.pearlId(c.getItem(i)))) c.setItem(i, ItemStack.EMPTY);
        }
    }

    // ---------------------------------------------------------------- clock

    private static void tickClock(MinecraftServer server) {
        long now = System.currentTimeMillis();
        long elapsed = Math.max(0, Math.min(now - lastClock, 10_000));
        lastClock = now;
        PearlClock.Settings s = cfg().clock();
        for (Prisoner pr : new ArrayList<>(data.prisoners.values())) {
            if (pr.freed) continue;
            pr.essence = PearlClock.drain(pr.essence, pr.servedMillis, elapsed, s);
            pr.servedMillis += elapsed;
            if (pr.essence <= 0) {
                pr.essence = 0;
                free(pr, "Your pearl ran out of essence. You are free.");
            }
        }
    }

    // ---------------------------------------------------------------- tracking

    private static void holderSeen(Prisoner pr, ServerPlayer holder) {
        BlockPos b = holder.blockPosition();
        pr.location.set(PearlLocation.Kind.PLAYER, dim(holder.level()), b.getX(), b.getY(), b.getZ(), System.currentTimeMillis());
        pr.location.holder = holder.getUUID();
        pr.location.holderName = holder.getGameProfile().name();
    }

    static String dim(Level level) {
        return level.dimension().identifier().toString();
    }

    private static void scanPearls(MinecraftServer server) {
        long now = System.currentTimeMillis();
        BanishedConfig c = cfg();
        PearlClock.Settings s = c.clock();
        Set<UUID> found = new HashSet<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            Inventory inv = p.getInventory();
            int spoiled = 0;
            for (int i = 0; i < inv.getContainerSize(); i++) {
                ItemStack stack = inv.getItem(i);
                if (BanishedItems.isSpoiled(stack, now, c)) {
                    spoiled += stack.getCount();
                    inv.setItem(i, ItemStack.EMPTY);
                    continue;
                }
                UUID id = BanishedItems.pearlId(stack);
                if (id == null) continue;
                Prisoner pr = active(id);
                if (pr == null || !found.add(id)) {
                    inv.setItem(i, ItemStack.EMPTY); // a freed pearl crumbles
                    continue;
                }
                holderSeen(pr, p);
                BanishedItems.updatePearl(stack, pr, s);
            }
            if (spoiled > 0) {
                p.giveExperiencePoints(spoiled * c.spoiledEssenceXp);
                Msg.actionBar(p, Msg.info(spoiled + " Player Essence spoiled into experience."));
            }
            ItemStack carried = p.containerMenu.getCarried();
            Prisoner held = active(BanishedItems.pearlId(carried));
            if (held != null && found.add(held.pearlId)) holderSeen(held, p);
        }

        Set<String> wantForced = new HashSet<>();
        var it = GROUND.entrySet().iterator();
        while (it.hasNext()) {
            var e = it.next();
            ItemEntity ie = e.getValue();
            Prisoner pr = active(e.getKey());
            if (!ie.isAlive() || pr == null) {
                it.remove();
                continue;
            }
            ServerLevel level = (ServerLevel) ie.level();
            double radius = level.dimension() == Level.NETHER ? WorldRulesMod.cfg().netherRadius : WorldRulesMod.cfg().worldRadius;
            if (Math.hypot(ie.getX(), ie.getZ()) > radius) {
                ie.discard();
                it.remove();
                free(pr, "Your pearl left the world. You are free.");
                continue;
            }
            found.add(pr.pearlId);
            BlockPos b = ie.blockPosition();
            pr.location.set(PearlLocation.Kind.GROUND, dim(level), b.getX(), b.getY(), b.getZ(), now);
            wantForced.add(dim(level) + "|" + (b.getX() >> 4) + "|" + (b.getZ() >> 4));
        }
        updateForcedChunks(server, wantForced);

        for (Prisoner pr : new ArrayList<>(data.prisoners.values())) {
            if (pr.freed || found.contains(pr.pearlId)) continue;
            PearlLocation loc = pr.location;
            if (loc.kind == PearlLocation.Kind.PLAYER && loc.holder != null && server.getPlayerList().getPlayer(loc.holder) == null) continue;
            searchNear(server, pr, now);
        }
    }

    /** Looks for a pearl in containers, item frames and container entities around where it was last seen. */
    private static void searchNear(MinecraftServer server, Prisoner pr, long now) {
        PearlLocation loc = pr.location;
        if (loc.dimension == null) return;
        ServerLevel level = null;
        for (ServerLevel l : server.getAllLevels()) {
            if (dim(l).equals(loc.dimension)) level = l;
        }
        if (level == null) return;
        int r = cfg().pearlSearchRadius;
        BlockPos center = new BlockPos(loc.x, loc.y, loc.z);
        if (level.getChunkSource().getChunkNow(loc.x >> 4, loc.z >> 4) == null) return; // unloaded: still where we last saw it
        BlockPos best = null;
        String what = null;
        double bestDist = Double.MAX_VALUE;
        for (int cx = (loc.x - r) >> 4; cx <= (loc.x + r) >> 4; cx++) {
            for (int cz = (loc.z - r) >> 4; cz <= (loc.z + r) >> 4; cz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    if (!(be instanceof Container cont) || be.getBlockPos().distSqr(center) > (double) r * r) continue;
                    if (contains(cont, pr.pearlId)) {
                        double d = be.getBlockPos().distSqr(center);
                        if (d < bestDist) {
                            bestDist = d;
                            best = be.getBlockPos();
                            what = be.getBlockState().getBlock().getName().getString();
                        }
                    }
                }
            }
        }
        if (best != null) {
            loc.set(PearlLocation.Kind.CONTAINER, dim(level), best.getX(), best.getY(), best.getZ(), now);
            loc.container = what;
            return;
        }
        AABB box = new AABB(center).inflate(r);
        for (Entity e : level.getEntities((Entity) null, box, x -> x instanceof ItemFrame || x instanceof Container)) {
            boolean has = e instanceof ItemFrame f ? pr.pearlId.equals(BanishedItems.pearlId(f.getItem())) : contains((Container) e, pr.pearlId);
            if (has) {
                BlockPos b = e.blockPosition();
                loc.set(e instanceof ItemFrame ? PearlLocation.Kind.ITEM_FRAME : PearlLocation.Kind.CONTAINER, dim(level), b.getX(), b.getY(), b.getZ(), now);
                if (!(e instanceof ItemFrame)) loc.container = e.getName().getString();
                return;
            }
        }
        if (loc.kind != PearlLocation.Kind.UNKNOWN) loc.kind = PearlLocation.Kind.UNKNOWN; // keep the coordinates as "last seen"
    }

    private static boolean contains(Container c, UUID pearlId) {
        for (int i = 0; i < c.getContainerSize(); i++) {
            if (pearlId.equals(BanishedItems.pearlId(c.getItem(i)))) return true;
        }
        return false;
    }

    private static void updateForcedChunks(MinecraftServer server, Set<String> want) {
        boolean changed = false;
        for (String key : new ArrayList<>(forcedChunks)) {
            if (want.contains(key)) continue;
            setForced(server, key, false);
            forcedChunks.remove(key);
            changed = true;
        }
        for (String key : want) {
            if (forcedChunks.add(key)) {
                setForced(server, key, true);
                changed = true;
            }
        }
        if (changed) JsonFiles.write(forcedFile(), forcedChunks.toArray(new String[0]));
    }

    private static void setForced(MinecraftServer server, String key, boolean forced) {
        String[] parts = key.split("\\|");
        for (ServerLevel l : server.getAllLevels()) {
            if (dim(l).equals(parts[0])) l.setChunkForced(Integer.parseInt(parts[1]), Integer.parseInt(parts[2]), forced);
        }
    }

    // ---------------------------------------------------------------- essence

    static EssenceBank bankEssence(UUID player, long now, boolean paused) {
        BanishedConfig c = cfg();
        EssenceBank b = data.essence.computeIfAbsent(player, k -> new EssenceBank());
        b.accrue(now, (long) (c.essenceIntervalHours * 3_600_000L), c.essenceMaxUnclaimed, paused);
        return b;
    }

    static boolean essencePaused(UUID player) {
        return data.prisoners.containsKey(player);
    }

    // ---------------------------------------------------------------- respawn points

    static String encodeRespawn(ServerPlayer.RespawnConfig cfg) {
        if (cfg == null) return null;
        return ServerPlayer.RespawnConfig.CODEC.encodeStart(JsonOps.INSTANCE, cfg).result().map(Object::toString).orElse(null);
    }

    static ServerPlayer.RespawnConfig decodeRespawn(String json) {
        if (json == null) return null;
        try {
            return ServerPlayer.RespawnConfig.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(json)).result().orElse(null);
        } catch (RuntimeException e) {
            return null;
        }
    }
}
