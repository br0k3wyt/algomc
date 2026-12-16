package net.algomc.order.fabric;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import java.util.List;
import java.util.UUID;
import net.algomc.core.util.Msg;
import net.algomc.order.logic.Group;
import net.algomc.order.logic.GroupManager;
import net.algomc.order.logic.PlayerRecord;
import net.algomc.order.logic.Rank;
import net.algomc.order.logic.Result;
import net.algomc.order.menu.OrderMenus;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.commands.suggestions.SuggestionProviders;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

/** Text commands for things a menu can't do well (typing names). /group alone opens the menu. */
public final class GroupCommands {
    private GroupCommands() {}

    public static final SuggestionProvider<CommandSourceStack> MY_GROUPS = SuggestionProviders.serverOnly((server, ctx, builder) -> {
        Entity e = ctx.getSource().entity();
        if (e == null) return SuggestionContext.suggest(Order.groups().all().stream().filter(g -> !g.deleted && !g.secret).map(g -> g.name), builder);
        return SuggestionContext.suggest(Order.groups().visibleGroups(e.getUUID()).stream().map(g -> g.name), builder);
    });
    public static final SuggestionProvider<CommandSourceStack> ALL_GROUPS = SuggestionProviders.serverOnly((server, ctx, builder) ->
        SuggestionContext.suggest(Order.groups().all().stream().filter(g -> !g.deleted && !g.secret).map(g -> g.name), builder));
    private static final SuggestionProvider<CommandSourceStack> COLORS = SuggestionProviders.serverOnly((server, ctx, builder) -> {
        List<String> names = new java.util.ArrayList<>(Order.colorNames());
        names.add("reset");
        return SuggestionContext.suggest(names, builder);
    });
    private static final SuggestionProvider<CommandSourceStack> INVITES = SuggestionProviders.serverOnly((server, ctx, builder) -> {
        Entity e = ctx.getSource().entity();
        if (e == null) return builder.buildFuture();
        return SuggestionContext.suggest(Order.groups().invitesFor(e.getUUID()).stream().map(g -> g.name), builder);
    });
    private static final SuggestionProvider<CommandSourceStack> PLAYERS = SuggestionProviders.serverOnly((server, ctx, builder) ->
        SuggestionContext.suggest(ctx.getSource().onlinePlayerNames(), builder));
    private static final SuggestionProvider<CommandSourceStack> RANKS = SuggestionProviders.serverOnly((server, ctx, builder) ->
        SuggestionContext.suggest(List.of("member", "mod", "admin"), builder));

    public static void register(CommandDispatcher<CommandSourceStack> d) {
        for (String root : new String[] {"group", "groups"}) {
            d.register(Commands.literal(root)
                .executes(c -> { OrderMenus.openMain(c.getSource().getPlayerOrException()); return 1; })
                .then(Commands.literal("menu").executes(c -> { OrderMenus.openMain(c.getSource().getPlayerOrException()); return 1; }))
                .then(Commands.literal("list").executes(GroupCommands::list))
                .then(Commands.literal("create")
                    .then(Commands.argument("name", StringArgument.word())
                        .executes(c -> result(c, Order.groups().create(me(c), StringArgument.getString(c, "name"), now())))))
                .then(Commands.literal("info")
                    .then(Commands.argument("group", StringArgument.word()).suggests(ALL_GROUPS).executes(GroupCommands::info)))
                .then(Commands.literal("invite")
                    .then(Commands.argument("group", StringArgument.word()).suggests(MY_GROUPS)
                        .then(Commands.argument("player", StringArgument.word()).suggests(PLAYERS)
                            .executes(c -> invite(c, Rank.MEMBER))
                            .then(Commands.argument("rank", StringArgument.word()).suggests(RANKS)
                                .executes(c -> invite(c, Rank.parse(StringArgument.getString(c, "rank"))))))))
                .then(Commands.literal("accept")
                    .then(Commands.argument("group", StringArgument.word()).suggests(INVITES)
                        .executes(c -> { Group g = group(c); return result(c, Order.groups().accept(me(c), g, now())); })))
                .then(Commands.literal("decline")
                    .then(Commands.argument("group", StringArgument.word()).suggests(INVITES)
                        .executes(c -> { Group g = group(c); return result(c, Order.groups().decline(me(c), g)); })))
                .then(Commands.literal("leave")
                    .then(Commands.argument("group", StringArgument.word()).suggests(MY_GROUPS)
                        .executes(c -> { Group g = group(c); return result(c, Order.groups().leave(me(c), g)); })))
                .then(Commands.literal("kick")
                    .then(Commands.argument("group", StringArgument.word()).suggests(MY_GROUPS)
                        .then(Commands.argument("player", StringArgument.word()).suggests(PLAYERS)
                            .executes(c -> result(c, Order.groups().kick(me(c), group(c), target(c)))))))
                .then(Commands.literal("rank")
                    .then(Commands.argument("group", StringArgument.word()).suggests(MY_GROUPS)
                        .then(Commands.argument("player", StringArgument.word()).suggests(PLAYERS)
                            .then(Commands.argument("rank", StringArgument.word()).suggests(RANKS)
                                .executes(c -> {
                                    Rank r = Rank.parse(StringArgument.getString(c, "rank"));
                                    if (r == null) return fail(c, "Ranks: member, mod, admin.");
                                    return result(c, Order.groups().setRank(me(c), group(c), target(c), r));
                                })))))
                .then(Commands.literal("transfer")
                    .then(Commands.argument("group", StringArgument.word()).suggests(MY_GROUPS)
                        .then(Commands.argument("player", StringArgument.word()).suggests(PLAYERS)
                            .executes(c -> result(c, Order.groups().transfer(me(c), group(c), target(c)))))))
                .then(Commands.literal("rename")
                    .then(Commands.argument("group", StringArgument.word()).suggests(MY_GROUPS)
                        .then(Commands.argument("name", StringArgument.word())
                            .executes(c -> result(c, Order.groups().rename(me(c), group(c), StringArgument.getString(c, "name")))))))
                .then(Commands.literal("banner")
                    .then(Commands.argument("group", StringArgument.word()).suggests(MY_GROUPS)
                        .executes(c -> {
                            var held = c.getSource().getPlayerOrException().getMainHandItem();
                            if (!held.is(net.minecraft.tags.ItemTags.BANNERS)) {
                                c.getSource().sendFailure(net.algomc.core.util.Msg.error("Hold the banner you want in your main hand."));
                                return 0;
                            }
                            return result(c, Order.groups().setBanner(me(c), group(c), net.algomc.order.menu.GroupBanners.encode(held)));
                        })))
                .then(Commands.literal("color")
                    .then(Commands.argument("group", StringArgument.word()).suggests(MY_GROUPS)
                        .then(Commands.argument("color", StringArgument.word()).suggests(COLORS)
                            .executes(c -> {
                                String name = StringArgument.getString(c, "color").toLowerCase(java.util.Locale.ROOT);
                                if (name.equals("reset") || name.equals("none")) return result(c, Order.groups().setColor(me(c), group(c), null));
                                net.minecraft.ChatFormatting f = Order.colorByName(name);
                                if (f == null) return fail(c, "Unknown colour " + name + ". Try gold, red, aqua, green...");
                                return result(c, Order.groups().setColor(me(c), group(c), f.name().toLowerCase(java.util.Locale.ROOT)));
                            }))))
                .then(Commands.literal("delete")
                    .then(Commands.argument("group", StringArgument.word()).suggests(MY_GROUPS)
                        .executes(c -> fail(c, "This can't be undone. Run /group delete " + group(c).name + " confirm"))
                        .then(Commands.literal("confirm")
                            .executes(c -> result(c, Order.groups().delete(me(c), group(c), now()))))))
                .then(Commands.literal("subgroup")
                    .then(Commands.argument("group", StringArgument.word()).suggests(MY_GROUPS)
                        .then(Commands.literal("create").then(Commands.argument("name", StringArgument.word())
                            .executes(c -> result(c, Order.groups().createSubgroup(me(c), group(c), StringArgument.getString(c, "name"), now())))))
                        .then(Commands.literal("add").then(Commands.argument("child", StringArgument.word()).suggests(MY_GROUPS)
                            .executes(c -> result(c, Order.groups().setParent(me(c), group(c, "child"), group(c))))))
                        .then(Commands.literal("remove").then(Commands.argument("child", StringArgument.word()).suggests(MY_GROUPS)
                            .executes(c -> result(c, Order.groups().removeParent(me(c), group(c, "child"))))))))
                .then(Commands.literal("ally")
                    .then(Commands.argument("group", StringArgument.word()).suggests(MY_GROUPS)
                        .then(Commands.argument("other", StringArgument.word()).suggests(ALL_GROUPS)
                            .executes(c -> result(c, Order.groups().declareAlliance(me(c), group(c), group(c, "other")))))))
                .then(Commands.literal("unally")
                    .then(Commands.argument("group", StringArgument.word()).suggests(MY_GROUPS)
                        .then(Commands.argument("other", StringArgument.word()).suggests(ALL_GROUPS)
                            .executes(c -> result(c, Order.groups().endAlliance(me(c), group(c), group(c, "other")))))))
            );
        }
    }

    private static long now() { return System.currentTimeMillis(); }

    private static UUID me(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        return c.getSource().getPlayerOrException().getUUID();
    }

    private static Group group(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        return group(c, "group");
    }

    private static Group group(CommandContext<CommandSourceStack> c, String arg) throws CommandSyntaxException {
        String name = StringArgument.getString(c, arg);
        Group g = Order.groups().byName(name);
        if (g == null) {
            throw new com.mojang.brigadier.exceptions.SimpleCommandExceptionType(Msg.error("No group called " + name + ".")).create();
        }
        return g;
    }

    private static UUID target(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        String name = StringArgument.getString(c, "player");
        PlayerRecord p = Order.groups().playerByName(name);
        if (p == null) {
            throw new com.mojang.brigadier.exceptions.SimpleCommandExceptionType(Msg.error(name + " has never joined this server.")).create();
        }
        return p.uuid;
    }

    private static int invite(CommandContext<CommandSourceStack> c, Rank rank) throws CommandSyntaxException {
        if (rank == null) return fail(c, "Ranks: member, mod, admin.");
        Group g = group(c);
        UUID target = target(c);
        Result r = Order.groups().invite(me(c), g, target, rank);
        if (r.ok()) {
            ServerPlayer online = c.getSource().getServer().getPlayerList().getPlayer(target);
            if (online != null) {
                online.sendSystemMessage(Msg.highlight("You were invited to " + g.name + " as " + rank.display()
                    + ". Open /group or run /group accept " + g.name));
            }
        }
        return result(c, r);
    }

    private static int list(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        GroupManager m = Order.groups();
        List<Group> groups = m.visibleGroups(p.getUUID());
        p.sendSystemMessage(Msg.highlight("Your groups (" + groups.size() + "):"));
        for (Group g : groups) {
            Rank r = m.effectiveRank(g, p.getUUID());
            p.sendSystemMessage(Msg.info(" " + g.name + " - " + r.display() + (g.personal ? " (personal)" : "")
                + (g.parentId != null ? " in " + m.parent(g).name : "")));
        }
        return groups.size();
    }

    private static int info(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        Group g = group(c);
        GroupManager m = Order.groups();
        CommandSourceStack s = c.getSource();
        s.sendSystemMessage(Msg.highlight(g.name + (g.personal ? " (personal group)" : "")));
        UUID owner = g.owner();
        s.sendSystemMessage(Msg.info("Owner: " + (owner == null ? "none" : m.nameOf(owner)) + ", members: " + g.members.size()));
        if (g.parentId != null) s.sendSystemMessage(Msg.info("Part of: " + m.parent(g).name));
        List<Group> kids = m.children(g);
        if (!kids.isEmpty()) s.sendSystemMessage(Msg.info("Sub-groups: " + String.join(", ", kids.stream().map(k -> k.name).toList())));
        List<String> allies = g.allianceDeclarations.stream().map(m::get).filter(o -> o != null && !o.deleted && m.isAllied(g, o)).map(o -> o.name).toList();
        if (!allies.isEmpty()) s.sendSystemMessage(Msg.info("Allies: " + String.join(", ", allies)));
        return 1;
    }

    private static int result(CommandContext<CommandSourceStack> c, Result r) {
        if (r.ok()) {
            c.getSource().sendSystemMessage(Msg.ok(r.message()));
            return 1;
        }
        c.getSource().sendSystemMessage(Msg.error(r.message()));
        return 0;
    }

    private static int fail(CommandContext<CommandSourceStack> c, String message) {
        c.getSource().sendSystemMessage(Msg.error(message));
        return 0;
    }
}
