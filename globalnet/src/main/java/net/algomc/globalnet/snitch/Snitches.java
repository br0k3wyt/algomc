package net.algomc.globalnet.snitch;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.StringArgument;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.algomc.core.AlgoCore;
import net.algomc.core.config.ConfigHandle;
import net.algomc.core.config.ConfigManager;
import net.algomc.core.data.JsonFiles;
import net.algomc.core.event.BlockPlacedCallback;
import net.algomc.core.util.Msg;
import net.algomc.globalnet.fabric.LocalSpeechCallback;
import net.algomc.globalnet.logic.Snitch;
import net.algomc.globalnet.logic.SnitchIndex;
import net.algomc.order.fabric.Order;
import net.algomc.order.logic.Group;
import net.algomc.order.logic.PermissionDef;
import net.algomc.order.logic.PermissionRegistry;
import net.algomc.order.logic.Rank;
import net.algomc.reinforcement.fabric.ReinforcementEvents;
import net.algomc.reinforcement.fabric.Reinforcements;
import net.algomc.reinforcement.logic.Reinforcement;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** Snitches log who comes by and what they do; plugs overhear local chat. Both alert their group. */
public final class Snitches {
    public static ConfigHandle<SnitchConfig> CONFIG;
    public static final PermissionDef ALERTS = PermissionRegistry.register("snitch.alerts", "Snitch alerts",
        "Get alerts from this group's snitches", Rank.MEMBER);
    public static final PermissionDef LOGS = PermissionRegistry.register("snitch.logs", "Snitch logs",
        "Read this group's snitch and plug logs", Rank.MEMBER);
    public static final PermissionDef MANAGE = PermissionRegistry.register("snitch.manage", "Manage snitches",
        "Rename this group's snitches and clear their logs", Rank.MOD);
    public static final PermissionDef LISTEN = PermissionRegistry.register("plug.listen", "Plug listening",
        "Hear what this group's plugs overhear", Rank.MEMBER);

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("MM-dd HH:mm").withZone(ZoneOffset.UTC);
    private static SnitchIndex index = new SnitchIndex();
    private static final Map<UUID, Set<String>> INSIDE = new HashMap<>();
    private static boolean dirty;
    private static int ticks;

    private Snitches() {}

    private static SnitchConfig cfg() {
        return CONFIG.get();
    }

    private static Path file() {
        return AlgoCore.dataDir().resolve("snitches.json");
    }

    static String dim(Level level) {
        return level.dimension().identifier().toString();
    }

    public static void init() {
        CONFIG = ConfigManager.register("snitches", SnitchConfig.class, SnitchConfig::new);
        ServerLifecycleEvents.SERVER_STARTED.register(s -> {
            index = new SnitchIndex();
            for (Snitch sn : JsonFiles.read(file(), Snitch[].class, new Snitch[0])) index.add(sn);
            INSIDE.clear();
            dirty = false;
        });
        AlgoCore.registerSaver(() -> {
            if (dirty && AlgoCore.server() != null) {
                JsonFiles.write(file(), index.all().toArray(new Snitch[0]));
                dirty = false;
            }
        });

        ReinforcementEvents.ADDED.register((level, pos, r) -> {
            Snitch.Type type = typeOf(level.getBlockState(pos));
            if (type == null || index.get(dim(level), pos.getX(), pos.getY(), pos.getZ()) != null) return;
            String name = (type == Snitch.Type.PLUG ? "Plug " : "Snitch ") + pos.getX() + " " + pos.getY() + " " + pos.getZ();
            index.add(new Snitch(type, dim(level), pos.getX(), pos.getY(), pos.getZ(), r.groupId, name, System.currentTimeMillis()));
            dirty = true;
        });
        ReinforcementEvents.REMOVED.register((level, pos, r) -> {
            if (index.remove(dim(level), pos.getX(), pos.getY(), pos.getZ()) != null) dirty = true;
        });

        PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, be) -> {
            if (player instanceof ServerPlayer p) record(p, level, pos, "break", blockName(state), true);
        });
        BlockPlacedCallback.EVENT.register((level, player, pos, state, stack) -> record(player, level, pos, "place", blockName(state), false));
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (player instanceof ServerPlayer p && level instanceof ServerLevel sl && hand == net.minecraft.world.InteractionHand.MAIN_HAND) {
                BlockState st = sl.getBlockState(hit.getBlockPos());
                if (st.getMenuProvider(sl, hit.getBlockPos()) instanceof MenuProvider && sl.getBlockEntity(hit.getBlockPos()) != null) {
                    record(p, sl, hit.getBlockPos(), "open", blockName(st), false);
                }
            }
            return InteractionResult.PASS;
        });
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (!(source.getEntity() instanceof ServerPlayer killer)) return;
            if (!(entity instanceof AbstractVillager) && !(entity instanceof Animal)) return;
            record(killer, entity.level(), entity.blockPosition(), "kill", entity.getType().getDescription().getString(), true);
        });
        ServerPlayConnectionEvents.JOIN.register((h, s, server) -> server.execute(() -> {
            ServerPlayer p = h.getPlayer();
            record(p, p.level(), p.blockPosition(), "login", "", true);
        }));
        ServerPlayConnectionEvents.DISCONNECT.register((h, server) -> {
            ServerPlayer p = h.getPlayer();
            INSIDE.remove(p.getUUID());
            record(p, p.level(), p.blockPosition(), "logout", "", true);
        });

        LocalSpeechCallback.EVENT.register((speaker, channel, groupId, message) -> overheard(speaker, message));

        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (++ticks % 10 == 0) checkEntries(server);
            if (ticks % 200 == 0) validate(server);
        });
        CommandRegistrationCallback.EVENT.register((d, r, e) -> registerCommands(d));
    }

    /** The snitch or plug at a block, or null. */
    public static Snitch at(Level level, BlockPos pos) {
        return index.get(dim(level), pos.getX(), pos.getY(), pos.getZ());
    }

    static Snitch.Type typeOf(BlockState state) {
        String id = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
        if (id.equals(cfg().snitchBlock)) return Snitch.Type.SNITCH;
        if (id.equals(cfg().plugBlock)) return Snitch.Type.PLUG;
        return null;
    }

    private static String blockName(BlockState state) {
        return state.getBlock().getName().getString();
    }

    private static List<Snitch> covering(Level level, double x, double y, double z) {
        return index.covering(dim(level), x, y, z, cfg().snitchRadius, cfg().plugRadius);
    }

    private static boolean ignored(Snitch s, ServerPlayer p) {
        return p.isSpectator();
    }

    /** Members of the owning group go to the separate safe log, without alerts. */
    private static boolean member(Snitch s, ServerPlayer p) {
        return cfg().snitchIgnoresMembers && Order.groups().isMember(s.groupId, p.getUUID());
    }

    /** Logs an action at every snitch watching the spot, alerting online members if asked. */
    private static void record(ServerPlayer p, Level level, BlockPos pos, String action, String detail, boolean alert) {
        for (Snitch s : covering(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5)) {
            if (s.type != Snitch.Type.SNITCH || ignored(s, p)) continue;
            Snitch.Entry entry = new Snitch.Entry(System.currentTimeMillis(), action, p.getGameProfile().name(), detail, pos.getX(), pos.getY(), pos.getZ());
            dirty = true;
            if (member(s, p)) {
                s.addSafe(entry, cfg().logLimit);
                continue;
            }
            s.add(entry, cfg().logLimit);
            if (alert) alert(level.getServer(), s, ALERTS, describe(action, p.getGameProfile().name(), detail) + " at " + pos.getX() + " " + pos.getY() + " " + pos.getZ());
        }
    }

    private static String describe(String action, String player, String detail) {
        return switch (action) {
            case "entry" -> player + " entered";
            case "login" -> player + " logged in";
            case "logout" -> player + " logged out";
            case "break" -> player + " broke " + detail;
            case "place" -> player + " placed " + detail;
            case "open" -> player + " opened " + detail;
            case "kill" -> player + " killed a " + detail;
            case "said" -> player + " said: " + detail;
            default -> player + " " + action + " " + detail;
        };
    }

    private static void alert(MinecraftServer server, Snitch s, PermissionDef perm, String text) {
        Group g = Order.group(s.groupId);
        if (g == null || g.deleted) return;
        MutableComponent line = Component.literal("[" + s.name + "] ").withStyle(s.type == Snitch.Type.PLUG ? ChatFormatting.DARK_PURPLE : ChatFormatting.DARK_AQUA)
            .append(Component.literal(text).withStyle(ChatFormatting.GRAY));
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (Order.hasPermission(s.groupId, p.getUUID(), perm.id())) p.sendSystemMessage(line);
        }
    }

    private static void checkEntries(MinecraftServer server) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            Set<String> now = new HashSet<>();
            Set<String> before = INSIDE.getOrDefault(p.getUUID(), Set.of());
            for (Snitch s : covering(p.level(), p.getX(), p.getY(), p.getZ())) {
                if (s.type != Snitch.Type.SNITCH || ignored(s, p)) continue;
                now.add(s.key());
                if (!before.contains(s.key())) {
                    BlockPos b = p.blockPosition();
                    Snitch.Entry entry = new Snitch.Entry(System.currentTimeMillis(), "entry", p.getGameProfile().name(), "", b.getX(), b.getY(), b.getZ());
                    dirty = true;
                    if (member(s, p)) {
                        s.addSafe(entry, cfg().logLimit);
                        continue;
                    }
                    s.add(entry, cfg().logLimit);
                    alert(server, s, ALERTS, p.getGameProfile().name() + " entered at " + b.getX() + " " + b.getY() + " " + b.getZ());
                }
            }
            INSIDE.put(p.getUUID(), now);
        }
    }

    private static void overheard(ServerPlayer speaker, String message) {
        for (Snitch s : covering(speaker.level(), speaker.getX(), speaker.getEyeY(), speaker.getZ())) {
            if (s.type != Snitch.Type.PLUG || speaker.isSpectator() || Order.groups().isMember(s.groupId, speaker.getUUID())) continue;
            BlockPos b = speaker.blockPosition();
            s.add(new Snitch.Entry(System.currentTimeMillis(), "said", speaker.getGameProfile().name(), message, b.getX(), b.getY(), b.getZ()), cfg().logLimit);
            dirty = true;
            alert(speaker.level().getServer(), s, LISTEN, "<" + speaker.getGameProfile().name() + "> " + message);
        }
    }

    /** Drops snitches whose block was changed or lost its reinforcement without us seeing it. */
    private static void validate(MinecraftServer server) {
        for (Snitch s : new ArrayList<>(index.all())) {
            ServerLevel level = levelOf(server, s.dimension);
            if (level == null || level.getChunkSource().getChunkNow(s.x >> 4, s.z >> 4) == null) continue;
            BlockPos pos = new BlockPos(s.x, s.y, s.z);
            Reinforcement r = Reinforcements.get(level, pos);
            if (typeOf(level.getBlockState(pos)) != s.type || r == null) {
                index.remove(s.dimension, s.x, s.y, s.z);
                dirty = true;
            } else if (r.groupId != s.groupId) {
                s.groupId = r.groupId;
                dirty = true;
            }
        }
    }

    private static ServerLevel levelOf(MinecraftServer server, String dim) {
        for (ServerLevel l : server.getAllLevels()) {
            if (dim(l).equals(dim)) return l;
        }
        return null;
    }

    // ---------------------------------------------------------------- commands

    private static Snitch lookedAt(ServerPlayer p) {
        HitResult hit = p.pick(6, 0, false);
        if (!(hit instanceof BlockHitResult bh) || hit.getType() != HitResult.Type.BLOCK) return null;
        BlockPos b = bh.getBlockPos();
        return index.get(dim(p.level()), b.getX(), b.getY(), b.getZ());
    }

    private static Snitch target(CommandSourceStack src, PermissionDef perm) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = src.getPlayerOrException();
        Snitch s = lookedAt(p);
        if (s == null) {
            p.sendSystemMessage(Msg.error("Look at a snitch or plug (a reinforced " + cfg().snitchBlock.replace("minecraft:", "") + " or "
                + cfg().plugBlock.replace("minecraft:", "") + ")."));
            return null;
        }
        if (!Order.hasPermission(s.groupId, p.getUUID(), perm.id())) {
            p.sendSystemMessage(Msg.error("You don't have permission for that in this snitch's group."));
            return null;
        }
        return s;
    }

    private static void registerCommands(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("snitch")
            .executes(c -> {
                CommandSourceStack src = c.getSource();
                src.sendSuccess(() -> Msg.highlight("Snitches: reinforce a " + cfg().snitchBlock.replace("minecraft:", "") + " (logs visitors) or a "
                    + cfg().plugBlock.replace("minecraft:", "") + " (a plug: overhears local chat) to a group."), false);
                src.sendSuccess(() -> Msg.info("/snitch list, /snitch log [page] (look at it), /snitch safelog [page] (your group's own actions), /snitch name <name>, /snitch clear"), false);
                return 1;
            })
            .then(Commands.literal("list").executes(c -> {
                ServerPlayer p = c.getSource().getPlayerOrException();
                int n = 0;
                for (Snitch s : index.all()) {
                    if (!Order.hasPermission(s.groupId, p.getUUID(), LOGS.id())) continue;
                    Group g = Order.group(s.groupId);
                    p.sendSystemMessage(Msg.info((s.type == Snitch.Type.PLUG ? "[Plug] " : "[Snitch] ") + s.name + " | " + Order.groups().displayName(g)
                        + " | " + s.x + " " + s.y + " " + s.z + " " + s.dimension.replace("minecraft:", "") + " | " + s.log.size() + " entries"));
                    if (++n >= 40) break;
                }
                if (n == 0) p.sendSystemMessage(Msg.info("You can't read any snitches."));
                return n;
            }))
            .then(Commands.literal("log")
                .executes(c -> showLog(c.getSource(), 1))
                .then(Commands.argument("page", IntegerArgument.integer(1)).executes(c -> showLog(c.getSource(), IntegerArgument.getInteger(c, "page")))))
            .then(Commands.literal("safelog")
                .executes(c -> showSafeLog(c.getSource(), 1))
                .then(Commands.argument("page", IntegerArgument.integer(1)).executes(c -> showSafeLog(c.getSource(), IntegerArgument.getInteger(c, "page")))))
            .then(Commands.literal("name").then(Commands.argument("name", StringArgument.greedyString()).executes(c -> {
                Snitch s = target(c.getSource(), MANAGE);
                if (s == null) return 0;
                String name = StringArgument.getString(c, "name");
                if (name.length() > 32) name = name.substring(0, 32);
                s.name = name;
                dirty = true;
                c.getSource().sendSuccess(() -> Msg.ok("Renamed to " + s.name + "."), false);
                return 1;
            })))
            .then(Commands.literal("clear").executes(c -> {
                Snitch s = target(c.getSource(), MANAGE);
                if (s == null) return 0;
                s.log.clear();
                if (s.safeLog != null) s.safeLog.clear();
                dirty = true;
                c.getSource().sendSuccess(() -> Msg.ok("Cleared the log of " + s.name + "."), false);
                return 1;
            })));
    }

    private static int showLog(CommandSourceStack src, int page) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        Snitch s = target(src, LOGS);
        if (s == null) return 0;
        return showEntries(src, s.name, s.log, page);
    }

    private static int showSafeLog(CommandSourceStack src, int page) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        Snitch s = target(src, LOGS);
        if (s == null) return 0;
        return showEntries(src, s.name + " safe log (your group)", s.safeLog == null ? List.of() : s.safeLog, page);
    }

    private static int showEntries(CommandSourceStack src, String title, List<Snitch.Entry> log, int page) {
        int size = cfg().logPageSize;
        int pages = Math.max(1, (log.size() + size - 1) / size);
        int pg = Math.min(page, pages);
        src.sendSuccess(() -> Msg.highlight(title + " (page " + pg + "/" + pages + ", newest first, times UTC)"), false);
        int start = log.size() - 1 - (pg - 1) * size;
        for (int i = start; i > start - size && i >= 0; i--) {
            Snitch.Entry e = log.get(i);
            String line = TIME.format(Instant.ofEpochMilli(e.at())) + " " + describe(e.action(), e.player(), e.detail()) + " (" + e.x() + " " + e.y() + " " + e.z() + ")";
            src.sendSuccess(() -> Msg.info(line), false);
        }
        if (log.isEmpty()) src.sendSuccess(() -> Msg.info("Nothing logged yet."), false);
        return 1;
    }

}
