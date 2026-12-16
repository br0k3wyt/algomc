package net.algomc.globalnet.fabric;

import com.google.gson.reflect.TypeToken;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.algomc.core.AlgoCore;
import net.algomc.core.config.ConfigHandle;
import net.algomc.core.config.ConfigManager;
import net.algomc.core.data.JsonFiles;
import net.algomc.core.util.Msg;
import net.algomc.globalnet.logic.Channel;
import net.algomc.globalnet.logic.ChatProfile;
import net.algomc.globalnet.logic.ChatRouter;
import net.algomc.order.fabric.GroupCommands;
import net.algomc.order.fabric.Order;
import net.algomc.order.logic.Group;
import net.algomc.order.logic.PermissionDef;
import net.algomc.order.logic.PermissionRegistry;
import net.algomc.order.logic.Rank;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.commands.suggestions.SuggestionProviders;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;

public final class GlobalNetMod implements ModInitializer {
    public static ConfigHandle<ChatConfig> CONFIG;
    public static final PermissionDef CHAT_READ = PermissionRegistry.register("chat.read", "Read group chat", "Receive this group's chat", Rank.MEMBER);
    public static final PermissionDef CHAT_WRITE = PermissionRegistry.register("chat.write", "Write group chat", "Send messages to this group's chat", Rank.MEMBER);

    private static Map<UUID, ChatProfile> profiles = new HashMap<>();
    private static boolean dirty;

    private static Path file() {
        return AlgoCore.dataDir().resolve("globalnet-chat.json");
    }

    static ChatProfile profile(UUID id) {
        return profiles.computeIfAbsent(id, u -> new ChatProfile());
    }

    static Channel channelOf(ChatProfile p) {
        if (p.channel != null) return p.channel;
        try {
            return Channel.valueOf(CONFIG.get().defaultChannel.toUpperCase());
        } catch (IllegalArgumentException e) {
            return Channel.LOCAL;
        }
    }

    static boolean isStaff(ServerPlayer p) {
        return p.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
    }

    @Override
    public void onInitialize() {
        CONFIG = ConfigManager.register("chat", ChatConfig.class, ChatConfig::new);
        net.algomc.globalnet.snitch.Snitches.init();
        ServerLifecycleEvents.SERVER_STARTED.register(s -> {
            profiles = JsonFiles.read(file(), new TypeToken<Map<UUID, ChatProfile>>() {}.getType(), new HashMap<>());
            dirty = false;
        });
        AlgoCore.registerSaver(() -> {
            if (AlgoCore.server() != null && dirty) {
                JsonFiles.write(file(), profiles);
                dirty = false;
            }
        });

        ServerMessageEvents.ALLOW_CHAT_MESSAGE.register((message, sender, params) -> {
            String text = message.signedContent();
            sender.level().getServer().execute(() -> speak(sender, text, null));
            return false;
        });
        CommandRegistrationCallback.EVENT.register((d, r, e) -> registerCommands(d));
    }

    // ---------------------------------------------------------------- sending

    /** Sends a message from a player in their current channel, or in the given one. */
    static void speak(ServerPlayer sender, String text, Channel override) {
        ChatProfile prof = profile(sender.getUUID());
        Channel channel = override != null ? override : channelOf(prof);
        int groupId = prof.groupId;
        Group group = null;
        if (channel == Channel.GROUP) {
            group = Order.group(groupId);
            if (group == null || group.deleted || !Order.hasPermission(groupId, sender.getUUID(), CHAT_WRITE.id())) {
                prof.channel = null;
                prof.groupId = -1;
                dirty = true;
                sender.sendSystemMessage(Msg.error("You can't chat in that group any more. Back to " + channelOf(prof).name().toLowerCase() + " chat."));
                channel = channelOf(prof);
                group = null;
            }
        }
        if (channel == Channel.ADMIN && !isStaff(sender)) {
            sender.sendSystemMessage(Msg.error("Only staff can use the admin channel."));
            return;
        }
        deliver(sender.level().getServer(), sender, channel, group, text);
    }

    private static void deliver(MinecraftServer server, ServerPlayer sender, Channel channel, Group group, String text) {
        List<ChatRouter.Listener> listeners = new ArrayList<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            listeners.add(new ChatRouter.Listener(p.getUUID(), p.level().dimension().identifier().toString(), p.getX(), p.getY(), p.getZ(),
                profile(p.getUUID()), isStaff(p)));
        }
        ChatRouter.Speaker speaker = new ChatRouter.Speaker(sender.getUUID(), sender.level().dimension().identifier().toString(),
            sender.getX(), sender.getY(), sender.getZ());
        int groupId = group == null ? -1 : group.id;
        boolean overhear = channel != Channel.NOTICES && (channel != Channel.ADMIN || CONFIG.get().adminOverhearable);
        Map<UUID, ChatRouter.Delivery> routes = ChatRouter.route(speaker, channel, groupId, listeners,
            id -> group != null && Order.hasPermission(group.id, id, CHAT_READ.id()), CONFIG.get().localRadius, overhear);

        String name = sender.getGameProfile().name();
        Component channelLine = format(channel, group, name, text);
        Component localLine = format(Channel.LOCAL, null, name, text);
        for (Map.Entry<UUID, ChatRouter.Delivery> e : routes.entrySet()) {
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            if (p != null) p.sendSystemMessage(e.getValue() == ChatRouter.Delivery.CHANNEL ? channelLine : localLine);
        }
        server.sendSystemMessage(channelLine); // console log
        if (overhear) LocalSpeechCallback.EVENT.invoker().onSpeech(sender, channel, groupId, text);
    }

    static Component format(Channel channel, Group group, String name, String text) {
        MutableComponent c = Component.empty();
        switch (channel) {
            case GLOBAL -> c.append(Component.literal("[G] ").withStyle(ChatFormatting.WHITE));
            case LOCAL -> c.append(Component.literal("[L] ").withStyle(ChatFormatting.YELLOW));
            case ADMIN -> c.append(Component.literal("[Admin] ").withStyle(ChatFormatting.RED));
            case GROUP -> c.append(Component.literal("[" + (group == null ? "?" : group.name) + "] ").withStyle(net.algomc.order.fabric.Order.color(group) != null ? net.algomc.order.fabric.Order.color(group) : ChatFormatting.GREEN));
            case NOTICES -> c.append(Component.literal("[Notice] ").withStyle(ChatFormatting.GOLD));
            default -> { }
        }
        if (channel == Channel.NOTICES) {
            return c.append(Component.literal(text).withStyle(ChatFormatting.GOLD));
        }
        c.append(Component.literal("<" + name + "> ").withStyle(ChatFormatting.WHITE));
        c.append(Component.literal(text).withStyle(channel == Channel.LOCAL ? ChatFormatting.WHITE : ChatFormatting.GRAY));
        return c;
    }

    /** Server-wide notice: always shown, can't be muted. */
    public static void notice(MinecraftServer server, String text) {
        Component line = format(Channel.NOTICES, null, "", text);
        server.getPlayerList().broadcastSystemMessage(line, false);
    }

    // ---------------------------------------------------------------- commands

    private static final SuggestionProvider<CommandSourceStack> MUTABLE = SuggestionProviders.serverOnly((server, ctx, builder) -> {
        List<String> out = new ArrayList<>(List.of("global", "local", "admin"));
        var e = ctx.getSource().entity();
        if (e != null) for (Group g : Order.groups().visibleGroups(e.getUUID())) out.add(g.name);
        return SuggestionContext.suggest(out, builder);
    });

    private static void registerCommands(CommandDispatcher<CommandSourceStack> d) {
        for (String root : new String[] {"global", "g"}) {
            d.register(Commands.literal(root)
                .executes(c -> setChannel(c, Channel.GLOBAL))
                .then(Commands.argument("message", StringArgument.greedyString()).executes(c -> once(c, Channel.GLOBAL))));
        }
        for (String root : new String[] {"local", "l"}) {
            d.register(Commands.literal(root)
                .executes(c -> setChannel(c, Channel.LOCAL))
                .then(Commands.argument("message", StringArgument.greedyString()).executes(c -> once(c, Channel.LOCAL))));
        }
        for (String root : new String[] {"admin", "a"}) {
            d.register(Commands.literal(root)
                .requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                .executes(c -> setChannel(c, Channel.ADMIN))
                .then(Commands.argument("message", StringArgument.greedyString()).executes(c -> once(c, Channel.ADMIN))));
        }
        d.register(Commands.literal("notice")
            .requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
            .then(Commands.argument("message", StringArgument.greedyString()).executes(c -> {
                notice(c.getSource().getServer(), StringArgument.getString(c, "message"));
                return 1;
            })));
        d.register(Commands.literal("chat")
            .executes(GlobalNetMod::showChat)
            .then(Commands.argument("group", StringArgument.word()).suggests(GroupCommands.MY_GROUPS).executes(GlobalNetMod::toggleGroup)
                .then(Commands.argument("message", StringArgument.greedyString()).executes(GlobalNetMod::groupOnce))));
        d.register(Commands.literal("mute")
            .executes(GlobalNetMod::listMutes)
            .then(Commands.argument("channel", StringArgument.word()).suggests(MUTABLE).executes(c -> mute(c, true))));
        d.register(Commands.literal("unmute")
            .then(Commands.argument("channel", StringArgument.word()).suggests(MUTABLE).executes(c -> mute(c, false))));
    }

    private static int setChannel(CommandContext<CommandSourceStack> c, Channel channel) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        ChatProfile prof = profile(p.getUUID());
        prof.channel = channel;
        prof.groupId = -1;
        dirty = true;
        p.sendSystemMessage(Msg.ok("You are now talking in " + channel.name().toLowerCase() + " chat."
            + (channel == Channel.LOCAL ? " (" + (int) CONFIG.get().localRadius + " blocks)" : "")));
        return 1;
    }

    private static int once(CommandContext<CommandSourceStack> c, Channel channel) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        speak(p, StringArgument.getString(c, "message"), channel);
        return 1;
    }

    private static Group chatGroup(ServerPlayer p, String name) {
        Group g = Order.groups().byName(name);
        if (g == null) {
            p.sendSystemMessage(Msg.error("No group called " + name + "."));
            return null;
        }
        if (!Order.hasPermission(g.id, p.getUUID(), CHAT_WRITE.id())) {
            p.sendSystemMessage(Msg.error("You can't chat in " + g.name + "."));
            return null;
        }
        return g;
    }

    private static int toggleGroup(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        Group g = chatGroup(p, StringArgument.getString(c, "group"));
        if (g == null) return 0;
        ChatProfile prof = profile(p.getUUID());
        dirty = true;
        if (prof.channel == Channel.GROUP && prof.groupId == g.id) {
            prof.channel = null;
            prof.groupId = -1;
            p.sendSystemMessage(Msg.info("Group chat off. You are talking in " + channelOf(prof).name().toLowerCase() + " chat."));
        } else {
            prof.channel = Channel.GROUP;
            prof.groupId = g.id;
            p.sendSystemMessage(Msg.ok("Now sending to " + g.name + ". People within " + (int) CONFIG.get().localRadius
                + " blocks can still overhear you. /chat " + g.name + " again to turn it off."));
        }
        return 1;
    }

    private static int groupOnce(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        Group g = chatGroup(p, StringArgument.getString(c, "group"));
        if (g == null) return 0;
        deliver(p.level().getServer(), p, Channel.GROUP, g, StringArgument.getString(c, "message"));
        return 1;
    }

    private static int showChat(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        ChatProfile prof = profile(p.getUUID());
        Channel ch = channelOf(prof);
        String where = ch == Channel.GROUP ? "group " + (Order.group(prof.groupId) == null ? "?" : Order.group(prof.groupId).name) : ch.name().toLowerCase();
        p.sendSystemMessage(Msg.highlight("You are talking in " + where + " chat."));
        p.sendSystemMessage(Msg.info("/global, /local, /chat <group> to switch. /g <msg>, /l <msg>, /chat <group> <msg> for one message."));
        p.sendSystemMessage(Msg.info("/mute <channel or group> hides it on your screen."));
        return 1;
    }

    private static String muteKey(ServerPlayer p, String text) {
        switch (text.toLowerCase()) {
            case "global": return Channel.GLOBAL.muteKey();
            case "local": return Channel.LOCAL.muteKey();
            case "admin": return Channel.ADMIN.muteKey();
            case "notices": case "notice": return null;
            default:
                Group g = Order.groups().byName(text);
                return g == null ? "" : Channel.groupKey(g.id);
        }
    }

    private static int mute(CommandContext<CommandSourceStack> c, boolean mute) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        String text = StringArgument.getString(c, "channel");
        String key = muteKey(p, text);
        if (key == null) {
            p.sendSystemMessage(Msg.error("Notices can't be muted."));
            return 0;
        }
        if (key.isEmpty()) {
            p.sendSystemMessage(Msg.error("No channel or group called " + text + "."));
            return 0;
        }
        ChatProfile prof = profile(p.getUUID());
        if (mute) prof.muted.add(key); else prof.muted.remove(key);
        dirty = true;
        p.sendSystemMessage(Msg.ok((mute ? "Muted " : "Unmuted ") + text + "."));
        return 1;
    }

    private static int listMutes(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        ChatProfile prof = profile(p.getUUID());
        if (prof.muted.isEmpty()) {
            p.sendSystemMessage(Msg.info("Nothing muted. /mute <channel or group>"));
            return 1;
        }
        List<String> names = new ArrayList<>();
        for (String k : prof.muted) {
            if (k.startsWith("group:")) {
                Group g = Order.group(Integer.parseInt(k.substring(6)));
                names.add(g == null ? k : g.name);
            } else {
                names.add(k);
            }
        }
        p.sendSystemMessage(Msg.info("Muted: " + String.join(", ", names)));
        return 1;
    }
}
