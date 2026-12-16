package net.algomc.order.menu;

import static net.algomc.order.menu.MenuUtil.button;
import static net.algomc.order.menu.MenuUtil.lore;

import eu.pb4.sgui.api.elements.GuiElementBuilder;
import eu.pb4.sgui.api.gui.SimpleGui;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.algomc.core.util.Msg;
import net.algomc.order.fabric.Order;
import net.algomc.order.logic.Group;
import net.algomc.order.logic.GroupManager;
import net.algomc.order.logic.PermissionDef;
import net.algomc.order.logic.PermissionRegistry;
import net.algomc.order.logic.PlayerRecord;
import net.algomc.order.logic.Rank;
import net.algomc.order.logic.Result;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** The /group menu: everything about groups without memorising commands. */
public final class OrderMenus {
    private OrderMenus() {}

    private static GroupManager m() { return Order.groups(); }
    private static long now() { return System.currentTimeMillis(); }

    private static boolean show(ServerPlayer p, Result r) {
        p.sendSystemMessage(r.ok() ? Msg.ok(r.message()) : Msg.error(r.message()));
        return r.ok();
    }

    // ------------------------------------------------------------------ main

    public static void openMain(ServerPlayer p) {
        openMain(p, 0);
    }

    public static void openMain(ServerPlayer p, int page) {
        SimpleGui gui = MenuUtil.chest(p, 6, "Your groups");
        List<Group> groups = m().visibleGroups(p.getUUID());
        int per = 45;
        int pages = Math.max(1, (groups.size() + per - 1) / per);
        page = Math.max(0, Math.min(page, pages - 1));
        for (int i = 0; i < per && page * per + i < groups.size(); i++) {
            Group g = groups.get(page * per + i);
            Rank r = m().effectiveRank(g, p.getUUID());
            GuiElementBuilder b = (g.personal ? new GuiElementBuilder(Items.PLAYER_HEAD) : bannerOf(g))
                .setName(Component.literal(g.name).withStyle(net.algomc.order.fabric.Order.color(g) != null ? net.algomc.order.fabric.Order.color(g) : ChatFormatting.YELLOW))
                .hideDefaultTooltip()
                .addLoreLine(lore("Your rank: " + r.display() + (g.members.containsKey(p.getUUID()) ? "" : " (through parent group)")))
                .addLoreLine(lore("Members: " + g.members.size()));
            if (g.personal) b.setProfile(p.getGameProfile());
            if (g.personal) b.addLoreLine(lore("Your personal group"));
            Group parent = m().parent(g);
            if (parent != null) b.addLoreLine(lore("Part of " + parent.name));
            b.setCallback(() -> openGroup(p, g));
            gui.setSlot(i, b);
        }
        MenuUtil.fillBottom(gui);
        final int pg = page;
        if (page > 0) gui.setSlot(45, button(Items.ARROW, "Previous page", ChatFormatting.WHITE).setCallback(() -> openMain(p, pg - 1)));
        if (page < pages - 1) gui.setSlot(53, button(Items.ARROW, "Next page", ChatFormatting.WHITE).setCallback(() -> openMain(p, pg + 1)));
        gui.setSlot(47, button(Items.WRITABLE_BOOK, "Create a group", ChatFormatting.GREEN)
            .addLoreLine(lore("Pick a name for a new group you own"))
            .setCallback(() -> MenuUtil.textInput(p, "New group name", "", name -> {
                show(p, m().create(p.getUUID(), name, now()));
                openMain(p);
            }, () -> openMain(p))));
        int invites = m().invitesFor(p.getUUID()).size();
        gui.setSlot(49, button(Items.PAPER, "Invites (" + invites + ")", invites > 0 ? ChatFormatting.GOLD : ChatFormatting.WHITE)
            .addLoreLine(lore("Groups that invited you"))
            .setCount(Math.max(1, Math.min(64, invites)))
            .setCallback(() -> openInvites(p)));
        gui.setSlot(51, button(Items.BOOK, "Help", ChatFormatting.AQUA)
            .addLoreLine(lore("Ranks: Owner > Admin > Mod > Member"))
            .addLoreLine(lore("Mods and above of a parent group can"))
            .addLoreLine(lore("manage its sub-groups."))
            .addLoreLine(lore("Alliances are informational only."))
            .addLoreLine(lore("Commands: /group invite, accept, kick, ..."))
            .addLoreLine(lore("Chat with a group: /chat <group>")));
        gui.open();
    }

    private static void openInvites(ServerPlayer p) {
        SimpleGui gui = MenuUtil.chest(p, 3, "Invites");
        List<Group> invites = m().invitesFor(p.getUUID());
        int slot = 0;
        for (Group g : invites) {
            if (slot >= 18) break;
            Rank r = g.invites.get(p.getUUID());
            gui.setSlot(slot++, bannerOf(g)
                .setName(Component.literal(g.name).withStyle(net.algomc.order.fabric.Order.color(g) != null ? net.algomc.order.fabric.Order.color(g) : ChatFormatting.YELLOW))
                .hideDefaultTooltip()
                .addLoreLine(lore("Invited as " + r.display()))
                .addLoreLine(lore("Left-click: accept"))
                .addLoreLine(lore("Right-click: decline"))
                .setCallback((i, type, action, gg) -> {
                    show(p, type.isRight ? m().decline(p.getUUID(), g) : m().accept(p.getUUID(), g, now()));
                    openInvites(p);
                }));
        }
        if (invites.isEmpty()) {
            gui.setSlot(13, button(Items.BARRIER, "No invites", ChatFormatting.GRAY));
        }
        gui.setSlot(18, button(Items.ARROW, "Back", ChatFormatting.WHITE).setCallback(() -> openMain(p)));
        gui.open();
    }

    // ------------------------------------------------------------------ group

    public static void openGroup(ServerPlayer p, Group g) {
        if (g.deleted) { openMain(p); return; }
        Rank r = m().effectiveRank(g, p.getUUID());
        if (r == null) { openMain(p); return; }
        SimpleGui gui = MenuUtil.chest(p, 6, g.name);
        GuiElementBuilder info = (g.personal ? new GuiElementBuilder(Items.PLAYER_HEAD) : bannerOf(g))
            .setName(Component.literal(g.name).withStyle(net.algomc.order.fabric.Order.color(g) != null ? net.algomc.order.fabric.Order.color(g) : ChatFormatting.YELLOW)).hideDefaultTooltip()
            .addLoreLine(lore("Your rank: " + r.display()))
            .addLoreLine(lore("Owner: " + (g.owner() == null ? "none" : m().nameOf(g.owner()))))
            .addLoreLine(lore("Members: " + g.members.size()));
        Group parent = m().parent(g);
        if (parent != null) info.addLoreLine(lore("Part of " + parent.name));
        if (!g.personal) {
            info.addLoreLine(lore("Click to set the group's banner"));
            info.setCallback(() -> openBannerPicker(p, g));
        }
        gui.setSlot(4, info);

        gui.setSlot(19, button(Items.PLAYER_HEAD, "Members", ChatFormatting.GREEN)
            .addLoreLine(lore("See members, change ranks, kick"))
            .setCallback(() -> openMembers(p, g, 0)));
        gui.setSlot(21, button(Items.NAME_TAG, "Invite a player", ChatFormatting.GREEN)
            .addLoreLine(lore("Type the player's name"))
            .setCallback(() -> MenuUtil.textInput(p, "Player to invite", "", name -> {
                PlayerRecord target = m().playerByName(name);
                if (target == null) {
                    p.sendSystemMessage(Msg.error(name + " has never joined this server."));
                    openGroup(p, g);
                    return;
                }
                openInviteRank(p, g, target);
            }, () -> openGroup(p, g))));
        gui.setSlot(23, button(Items.WRITABLE_BOOK, "Permissions", ChatFormatting.GREEN)
            .addLoreLine(lore("Choose what each rank can do"))
            .setCallback(() -> openPermissions(p, g, 0)));
        gui.setSlot(25, button(Items.BANNER.lightBlue(), "Sub-groups", ChatFormatting.GREEN)
            .addLoreLine(lore("Groups inside this one, e.g. towns in a nation"))
            .setCallback(() -> openSubgroups(p, g)));
        gui.setSlot(37, button(Items.SHIELD, "Alliances", ChatFormatting.GREEN)
            .addLoreLine(lore("Informational, grants no permissions"))
            .setCallback(() -> openAlliances(p, g)));
        gui.setSlot(39, button(Items.OAK_SIGN, "Rename", ChatFormatting.GREEN)
            .setCallback(() -> MenuUtil.textInput(p, "New name", g.name, name -> {
                show(p, m().rename(p.getUUID(), g, name));
                openGroup(p, g);
            }, () -> openGroup(p, g))));
        if (g.members.containsKey(p.getUUID()) && g.members.get(p.getUUID()) != Rank.OWNER) {
            gui.setSlot(41, button(Items.IRON_DOOR, "Leave group", ChatFormatting.RED)
                .setCallback(() -> confirm(p, "Leave " + g.name + "?", () -> {
                    show(p, m().leave(p.getUUID(), g));
                    openMain(p);
                }, () -> openGroup(p, g))));
        }
        if (g.members.get(p.getUUID()) == Rank.OWNER && !g.personal) {
            gui.setSlot(43, button(Items.TNT, "Delete group", ChatFormatting.RED)
                .addLoreLine(lore("Can't be undone. Its reinforcements"))
                .addLoreLine(lore("stay but take 4x damage."))
                .setCallback(() -> confirm(p, "Delete " + g.name + "?", () -> {
                    show(p, m().delete(p.getUUID(), g, now()));
                    openMain(p);
                }, () -> openGroup(p, g))));
        }
        MenuUtil.fillBottom(gui);
        gui.setSlot(45, button(Items.ARROW, "Back", ChatFormatting.WHITE).setCallback(() -> openMain(p)));
        gui.open();
    }

    private static void openInviteRank(ServerPlayer p, Group g, PlayerRecord target) {
        SimpleGui gui = MenuUtil.chest(p, 3, "Invite " + target.name + " as...");
        Rank[] ranks = {Rank.MEMBER, Rank.MOD, Rank.ADMIN};
        int[] slots = {11, 13, 15};
        for (int i = 0; i < ranks.length; i++) {
            Rank rank = ranks[i];
            gui.setSlot(slots[i], button(Items.NAME_TAG, rank.display(), ChatFormatting.YELLOW).setCallback(() -> {
                Result r = m().invite(p.getUUID(), g, target.uuid, rank);
                show(p, r);
                ServerPlayer online = p.level().getServer().getPlayerList().getPlayer(target.uuid);
                if (r.ok() && online != null) {
                    online.sendSystemMessage(Msg.highlight("You were invited to " + g.name + " as " + rank.display() + ". Open /group to answer."));
                }
                openGroup(p, g);
            }));
        }
        gui.setSlot(18, button(Items.ARROW, "Back", ChatFormatting.WHITE).setCallback(() -> openGroup(p, g)));
        gui.open();
    }

    // ------------------------------------------------------------------ members

    private static void openMembers(ServerPlayer p, Group g, int page) {
        SimpleGui gui = MenuUtil.chest(p, 6, g.name + ": members");
        List<Map.Entry<UUID, Rank>> members = new ArrayList<>(g.members.entrySet());
        members.sort(Comparator.comparing((Map.Entry<UUID, Rank> e) -> -e.getValue().ordinal()).thenComparing(e -> m().nameOf(e.getKey()).toLowerCase()));
        List<Map.Entry<UUID, Rank>> invites = new ArrayList<>(g.invites.entrySet());
        int total = members.size() + invites.size();
        int per = 45;
        int pages = Math.max(1, (total + per - 1) / per);
        page = Math.max(0, Math.min(page, pages - 1));
        for (int i = 0; i < per; i++) {
            int idx = page * per + i;
            if (idx >= total) break;
            if (idx < members.size()) {
                Map.Entry<UUID, Rank> e = members.get(idx);
                UUID target = e.getKey();
                gui.setSlot(i, new GuiElementBuilder(Items.PLAYER_HEAD)
                    .setProfile(target)
                    .setName(Component.literal(m().nameOf(target)).withStyle(ChatFormatting.YELLOW))
                    .hideDefaultTooltip()
                    .addLoreLine(lore(e.getValue().display()))
                    .addLoreLine(lore("Click to manage"))
                    .setCallback(() -> openMember(p, g, target)));
            } else {
                Map.Entry<UUID, Rank> e = invites.get(idx - members.size());
                UUID target = e.getKey();
                gui.setSlot(i, new GuiElementBuilder(Items.PAPER)
                    .setName(Component.literal(m().nameOf(target) + " (invited)").withStyle(ChatFormatting.GRAY))
                    .addLoreLine(lore("Invited as " + e.getValue().display()))
                    .addLoreLine(lore("Click to cancel the invite"))
                    .setCallback(() -> {
                        show(p, m().revokeInvite(p.getUUID(), g, target));
                        openMembers(p, g, 0);
                    }));
            }
        }
        MenuUtil.fillBottom(gui);
        final int pg = page;
        gui.setSlot(45, button(Items.ARROW, "Back", ChatFormatting.WHITE).setCallback(() -> openGroup(p, g)));
        if (page > 0) gui.setSlot(48, button(Items.ARROW, "Previous page", ChatFormatting.WHITE).setCallback(() -> openMembers(p, g, pg - 1)));
        if (page < pages - 1) gui.setSlot(50, button(Items.ARROW, "Next page", ChatFormatting.WHITE).setCallback(() -> openMembers(p, g, pg + 1)));
        gui.open();
    }

    private static void openMember(ServerPlayer p, Group g, UUID target) {
        Rank rank = g.members.get(target);
        if (rank == null) { openMembers(p, g, 0); return; }
        String name = m().nameOf(target);
        SimpleGui gui = MenuUtil.chest(p, 3, g.name + ": " + name);
        gui.setSlot(4, new GuiElementBuilder(Items.PLAYER_HEAD).setProfile(target)
            .setName(Component.literal(name).withStyle(ChatFormatting.YELLOW)).hideDefaultTooltip().addLoreLine(lore(rank.display())));
        if (rank.ordinal() < Rank.ADMIN.ordinal()) {
            gui.setSlot(11, button(Items.DYE.lime(), "Promote to " + rank.above().display(), ChatFormatting.GREEN).setCallback(() -> {
                show(p, m().setRank(p.getUUID(), g, target, rank.above()));
                openMember(p, g, target);
            }));
        }
        if (rank != Rank.MEMBER && rank != Rank.OWNER) {
            gui.setSlot(13, button(Items.DYE.orange(), "Demote to " + rank.below().display(), ChatFormatting.GOLD).setCallback(() -> {
                show(p, m().setRank(p.getUUID(), g, target, rank.below()));
                openMember(p, g, target);
            }));
        }
        if (rank != Rank.OWNER) {
            gui.setSlot(15, button(Items.BARRIER, "Remove from group", ChatFormatting.RED).setCallback(() ->
                confirm(p, "Remove " + name + "?", () -> {
                    show(p, m().kick(p.getUUID(), g, target));
                    openMembers(p, g, 0);
                }, () -> openMember(p, g, target))));
        }
        if (g.members.get(p.getUUID()) == Rank.OWNER && !target.equals(p.getUUID()) && !g.personal) {
            gui.setSlot(22, button(Items.GOLDEN_HELMET, "Make owner", ChatFormatting.GOLD)
                .addLoreLine(lore("You become Admin"))
                .setCallback(() -> confirm(p, "Give " + g.name + " to " + name + "?", () -> {
                    show(p, m().transfer(p.getUUID(), g, target));
                    openMembers(p, g, 0);
                }, () -> openMember(p, g, target))));
        }
        gui.setSlot(18, button(Items.ARROW, "Back", ChatFormatting.WHITE).setCallback(() -> openMembers(p, g, 0)));
        gui.open();
    }

    // ------------------------------------------------------------------ permissions

    private static void openPermissions(ServerPlayer p, Group g, int page) {
        SimpleGui gui = MenuUtil.chest(p, 6, g.name + ": permissions");
        List<PermissionDef> perms = PermissionRegistry.all();
        int per = 5;
        int pages = Math.max(1, (perms.size() + per - 1) / per);
        page = Math.max(0, Math.min(page, pages - 1));
        Rank[] ranks = {Rank.MEMBER, Rank.MOD, Rank.ADMIN};
        final int pg = page;
        for (int row = 0; row < per; row++) {
            int idx = page * per + row;
            if (idx >= perms.size()) break;
            PermissionDef def = perms.get(idx);
            gui.setSlot(row * 9, button(Items.BOOK, def.name(), ChatFormatting.YELLOW)
                .addLoreLine(lore(def.description()))
                .addLoreLine(lore("Default: " + def.defaultMinimum().display() + " and above")));
            var allowed = m().ranksWith(g, def.id());
            for (int i = 0; i < ranks.length; i++) {
                Rank rank = ranks[i];
                boolean on = allowed.contains(rank);
                gui.setSlot(row * 9 + 2 + i * 2, button(on ? Items.DYE.lime() : Items.DYE.gray(), rank.display() + ": " + (on ? "allowed" : "denied"),
                    on ? ChatFormatting.GREEN : ChatFormatting.DARK_GRAY)
                    .addLoreLine(lore("Click to toggle"))
                    .setCallback(() -> {
                        show(p, m().setPermission(p.getUUID(), g, def.id(), rank, !on));
                        openPermissions(p, g, pg);
                    }));
            }
            gui.setSlot(row * 9 + 8, button(Items.DYE.yellow(), "Owner: always allowed", ChatFormatting.GOLD));
        }
        MenuUtil.fillBottom(gui);
        gui.setSlot(45, button(Items.ARROW, "Back", ChatFormatting.WHITE).setCallback(() -> openGroup(p, g)));
        if (page > 0) gui.setSlot(48, button(Items.ARROW, "Previous page", ChatFormatting.WHITE).setCallback(() -> openPermissions(p, g, pg - 1)));
        if (page < pages - 1) gui.setSlot(50, button(Items.ARROW, "Next page", ChatFormatting.WHITE).setCallback(() -> openPermissions(p, g, pg + 1)));
        gui.open();
    }

    // ------------------------------------------------------------------ banner

    /** A menu icon showing the group's banner (plain white if none is set). */
    public static GuiElementBuilder bannerOf(Group g) {
        ItemStack stack = GroupBanners.decode(g.banner);
        return stack.isEmpty() ? new GuiElementBuilder(Items.BANNER.white()) : GuiElementBuilder.from(stack);
    }

    private static void openBannerPicker(ServerPlayer p, Group g) {
        SimpleGui gui = MenuUtil.chest(p, 6, g.name + ": choose a banner");
        var inv = p.getInventory();
        int slot = 0;
        for (int i = 0; i < inv.getContainerSize() && slot < 45; i++) {
            ItemStack st = inv.getItem(i);
            if (!st.is(net.minecraft.tags.ItemTags.BANNERS)) continue;
            ItemStack copy = st.copyWithCount(1);
            gui.setSlot(slot++, GuiElementBuilder.from(copy).addLoreLine(lore("Click: use this as " + g.name + "'s banner"))
                .setCallback(() -> {
                    show(p, m().setBanner(p.getUUID(), g, GroupBanners.encode(copy)));
                    openGroup(p, g);
                }));
        }
        if (slot == 0) {
            gui.setSlot(22, button(Items.BARRIER, "No banners in your inventory", ChatFormatting.GRAY)
                .addLoreLine(lore("Make or carry the banner you want, then come back")));
        }
        MenuUtil.fillBottom(gui);
        gui.setSlot(45, button(Items.ARROW, "Back", ChatFormatting.WHITE).setCallback(() -> openGroup(p, g)));
        gui.setSlot(49, button(Items.BANNER.white(), "Plain banner", ChatFormatting.WHITE)
            .addLoreLine(lore("Reset to a plain white banner"))
            .setCallback(() -> {
                show(p, m().setBanner(p.getUUID(), g, null));
                openGroup(p, g);
            }));
        gui.open();
    }

    // ------------------------------------------------------------------ hierarchy

    private static void openSubgroups(ServerPlayer p, Group g) {
        SimpleGui gui = MenuUtil.chest(p, 6, g.name + ": sub-groups");
        Group parent = m().parent(g);
        if (parent != null) {
            gui.setSlot(4, button(Items.BANNER.purple(), "Part of " + parent.name, ChatFormatting.LIGHT_PURPLE)
                .addLoreLine(lore("Left-click: open " + parent.name))
                .addLoreLine(lore("Right-click: leave " + parent.name))
                .setCallback((i, type, action, gg) -> {
                    if (type.isRight) {
                        confirm(p, "Take " + g.name + " out of " + parent.name + "?", () -> {
                            show(p, m().removeParent(p.getUUID(), g));
                            openSubgroups(p, g);
                        }, () -> openSubgroups(p, g));
                    } else if (m().effectiveRank(parent, p.getUUID()) != null) {
                        openGroup(p, parent);
                    }
                }));
        } else {
            gui.setSlot(4, button(Items.BANNER.white(), "Not part of another group", ChatFormatting.GRAY));
        }
        List<Group> kids = m().children(g);
        for (int i = 0; i < kids.size() && i < 27; i++) {
            Group k = kids.get(i);
            gui.setSlot(9 + i, bannerOf(k).setName(Component.literal(k.name).withStyle(ChatFormatting.AQUA)).hideDefaultTooltip()
                .addLoreLine(lore("Members: " + k.members.size()))
                .addLoreLine(lore("Left-click: open"))
                .addLoreLine(lore("Right-click: remove from " + g.name))
                .setCallback((idx, type, action, gg) -> {
                    if (type.isRight) {
                        confirm(p, "Remove " + k.name + " from " + g.name + "?", () -> {
                            show(p, m().removeParent(p.getUUID(), k));
                            openSubgroups(p, g);
                        }, () -> openSubgroups(p, g));
                    } else if (m().effectiveRank(k, p.getUUID()) != null) {
                        openGroup(p, k);
                    }
                }));
        }
        MenuUtil.fillBottom(gui);
        gui.setSlot(45, button(Items.ARROW, "Back", ChatFormatting.WHITE).setCallback(() -> openGroup(p, g)));
        gui.setSlot(48, button(Items.WRITABLE_BOOK, "Create a sub-group", ChatFormatting.GREEN).setCallback(() ->
            MenuUtil.textInput(p, "Sub-group name", "", name -> {
                show(p, m().createSubgroup(p.getUUID(), g, name, now()));
                openSubgroups(p, g);
            }, () -> openSubgroups(p, g))));
        gui.setSlot(50, button(Items.LEAD, "Add a group you own", ChatFormatting.GREEN)
            .addLoreLine(lore("Places one of your groups inside " + g.name))
            .setCallback(() -> MenuUtil.textInput(p, "Group to add", "", name -> {
                Group child = m().byName(name);
                if (child == null) p.sendSystemMessage(Msg.error("No group called " + name + "."));
                else show(p, m().setParent(p.getUUID(), child, g));
                openSubgroups(p, g);
            }, () -> openSubgroups(p, g))));
        gui.open();
    }

    // ------------------------------------------------------------------ alliances

    private static void openAlliances(ServerPlayer p, Group g) {
        SimpleGui gui = MenuUtil.chest(p, 6, g.name + ": alliances");
        List<Group> declared = new ArrayList<>();
        for (int id : g.allianceDeclarations) {
            Group o = m().get(id);
            if (o != null && !o.deleted) declared.add(o);
        }
        List<Group> incoming = new ArrayList<>();
        for (Group o : m().all()) {
            if (!o.deleted && o.allianceDeclarations.contains(g.id) && !g.allianceDeclarations.contains(o.id)) incoming.add(o);
        }
        int slot = 0;
        for (Group o : declared) {
            if (slot >= 45) break;
            boolean mutual = m().isAllied(g, o);
            gui.setSlot(slot++, button(mutual ? Items.SHIELD : Items.PAPER, o.name, mutual ? ChatFormatting.GREEN : ChatFormatting.GRAY)
                .addLoreLine(lore(mutual ? "Allied" : "You declared, waiting for them"))
                .addLoreLine(lore("Click to end the alliance"))
                .setCallback(() -> confirm(p, "End alliance with " + o.name + "?", () -> {
                    show(p, m().endAlliance(p.getUUID(), g, o));
                    openAlliances(p, g);
                }, () -> openAlliances(p, g))));
        }
        for (Group o : incoming) {
            if (slot >= 45) break;
            gui.setSlot(slot++, button(Items.BELL, o.name + " wants an alliance", ChatFormatting.GOLD)
                .addLoreLine(lore("Click to declare it back"))
                .setCallback(() -> {
                    show(p, m().declareAlliance(p.getUUID(), g, o));
                    openAlliances(p, g);
                }));
        }
        MenuUtil.fillBottom(gui);
        gui.setSlot(45, button(Items.ARROW, "Back", ChatFormatting.WHITE).setCallback(() -> openGroup(p, g)));
        gui.setSlot(49, button(Items.WRITABLE_BOOK, "Declare an alliance", ChatFormatting.GREEN).setCallback(() ->
            MenuUtil.textInput(p, "Group to ally", "", name -> {
                Group o = m().byName(name);
                if (o == null) p.sendSystemMessage(Msg.error("No group called " + name + "."));
                else show(p, m().declareAlliance(p.getUUID(), g, o));
                openAlliances(p, g);
            }, () -> openAlliances(p, g))));
        gui.open();
    }

    // ------------------------------------------------------------------ confirm

    public static void confirm(ServerPlayer p, String question, Runnable yes, Runnable no) {
        SimpleGui gui = MenuUtil.chest(p, 3, question);
        gui.setSlot(11, button(Items.DYE.lime(), "Yes", ChatFormatting.GREEN).setCallback(yes));
        gui.setSlot(13, button(Items.PAPER, question, ChatFormatting.WHITE));
        gui.setSlot(15, button(Items.DYE.red(), "No", ChatFormatting.RED).setCallback(no));
        gui.open();
    }
}
