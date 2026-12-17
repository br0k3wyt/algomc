package net.algomc.reinforcement.fabric;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import java.util.ArrayList;
import java.util.List;
import net.algomc.core.util.Msg;
import net.algomc.order.fabric.GroupCommands;
import net.algomc.order.fabric.Order;
import net.algomc.order.logic.Group;
import net.algomc.reinforcement.logic.Reinforcement;
import net.algomc.reinforcement.logic.Tier;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.commands.suggestions.SuggestionProviders;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;

/** /build: fortify mode, hand mode (/bh), confirm (/bc), assign (/ba), area, material. */
public final class BuildCommands {
    private BuildCommands() {}

    private static final SuggestionProvider<CommandSourceStack> MATERIALS = SuggestionProviders.serverOnly((server, ctx, builder) -> {
        List<String> ids = new ArrayList<>();
        for (Tier t : Reinforcements.config().tiers) ids.add(t.id);
        return SuggestionContext.suggest(ids, builder);
    });

    private static final SuggestionProvider<CommandSourceStack> ASSIGNABLE = SuggestionProviders.serverOnly((server, ctx, builder) -> {
        var e = ctx.getSource().entity();
        List<String> names = new ArrayList<>();
        names.add("private");
        if (e != null) {
            for (Group g : Order.groups().visibleGroups(e.getUUID())) {
                if (Order.hasPermission(g.id, e.getUUID(), ReinforcementPermissions.REINFORCE.id())) names.add(g.name);
            }
        }
        return SuggestionContext.suggest(names, builder);
    });

    public static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("build")
            .executes(c -> setBuild(c, null))
            .then(Commands.literal("material")
                .executes(BuildCommands::listMaterials)
                .then(Commands.argument("material", StringArgument.word()).suggests(MATERIALS).executes(BuildCommands::setMaterial)))
            .then(Commands.literal("assign")
                .executes(c -> assign(c, null))
                .then(Commands.argument("group", StringArgument.word()).suggests(ASSIGNABLE).executes(c -> assign(c, StringArgument.getString(c, "group")))))
            .then(Commands.literal("hand").executes(BuildCommands::toggleHand))
            .then(Commands.literal("confirm").executes(BuildCommands::confirmHand))
            .then(Commands.literal("clear").executes(BuildCommands::clearHand))
            .then(Commands.literal("area")
                .executes(BuildCommands::toggleCorners)
                .then(areaArg("up"))
                .then(areaArg("down")))
            .then(Commands.literal("bypass").executes(BuildCommands::toggleBypass))
            .then(Commands.literal("info").executes(BuildCommands::toggleInfo))
            .then(Commands.literal("status").executes(BuildCommands::status))
        );
        d.register(Commands.literal("bh").executes(BuildCommands::toggleHand));
        d.register(Commands.literal("bc").executes(BuildCommands::confirmHand));
        d.register(Commands.literal("ba")
            .executes(c -> assign(c, null))
            .then(Commands.argument("group", StringArgument.word()).suggests(ASSIGNABLE).executes(c -> assign(c, StringArgument.getString(c, "group")))));
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> areaArg(String dir) {
        return Commands.literal(dir)
            .executes(c -> expandArea(c, dir, 1))
            .then(Commands.argument("blocks", IntegerArgument.integer(1, 64))
                .executes(c -> expandArea(c, dir, IntegerArgument.getInteger(c, "blocks"))));
    }

    private static ServerPlayer player(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        return c.getSource().getPlayerOrException();
    }

    private static int setBuild(CommandContext<CommandSourceStack> c, Boolean on) throws CommandSyntaxException {
        ServerPlayer p = player(c);
        BuildSession s = ReinforcementLogic.session(p);
        boolean target = on == null ? !s.buildMode : on;
        if (target && (s.tierId == null || Reinforcements.tier(s.tierId) == null)) {
            p.sendSystemMessage(Msg.error("Choose a material first: /build material <material>"));
            return 0;
        }
        s.buildMode = target;
        if (target) {
            Group g = ReinforcementLogic.targetGroup(p);
            p.sendSystemMessage(Msg.ok("Build mode on: blocks you place are reinforced with " + Reinforcements.tier(s.tierId).name
                + " for " + ReinforcementLogic.groupName(g) + "."));
        } else {
            p.sendSystemMessage(Msg.info("Build mode off."));
        }
        return 1;
    }

    private static int listMaterials(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = player(c);
        String dim = Reinforcements.dimension(p.level());
        p.sendSystemMessage(Msg.highlight("Reinforcement materials:"));
        for (Tier t : Reinforcements.config().tiers) {
            p.sendSystemMessage(Msg.info(" " + t.id + " (" + t.item + "): " + t.hits + " hits, matures in "
                + ReinforcementLogic.fmt(t.matureHours) + "h" + (t.allowedIn(dim) ? "" : " [not usable here]")));
        }
        return 1;
    }

    private static int setMaterial(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = player(c);
        String text = StringArgument.getString(c, "material");
        Tier t = Reinforcements.findTier(text);
        if (t == null) {
            p.sendSystemMessage(Msg.error("Unknown material " + text + ". See /build material"));
            return 0;
        }
        BuildSession s = ReinforcementLogic.session(p);
        s.tierId = t.id;
        p.sendSystemMessage(Msg.ok("Material set to " + t.name + " (" + t.hits + " hits)."
            + (t.allowedIn(Reinforcements.dimension(p.level())) ? "" : " It can't be used in this dimension.")));
        return 1;
    }

    /**
     * /build assign [group]: future reinforcements go to the group (no group = your private group). If you have
     * a hand-mode selection, its reinforced blocks are moved to the group too, but only when every one of them is
     * in your own private group. Anything reinforced by a shared or someone else's group blocks the whole move.
     */
    private static int assign(CommandContext<CommandSourceStack> c, String name) throws CommandSyntaxException {
        ServerPlayer p = player(c);
        BuildSession s = ReinforcementLogic.session(p);
        Group g;
        if (name == null || name.equalsIgnoreCase("private")) {
            g = Order.groups().secretGroup(p.getUUID(), System.currentTimeMillis());
        } else {
            g = Order.groups().byName(name);
            if (g == null) {
                p.sendSystemMessage(Msg.error("No group called " + name + "."));
                return 0;
            }
            if (!Order.hasPermission(g.id, p.getUUID(), ReinforcementPermissions.REINFORCE.id())) {
                p.sendSystemMessage(Msg.error("You can't reinforce to " + g.name + "."));
                return 0;
            }
        }
        String shown = ReinforcementLogic.groupName(g);
        if (!s.selection.isEmpty()) {
            if (s.selectionLevel != p.level().dimension()) {
                s.selection.clear();
                p.sendSystemMessage(Msg.error("Your selection was in another dimension and has been cleared. Nothing was changed."));
                return 0;
            }
            ServerLevel level = p.level();
            List<BlockPos> move = new ArrayList<>();
            int notYours = 0, already = 0;
            for (BlockPos pos : s.selection) {
                Reinforcement r = Reinforcements.get(level, pos);
                if (r == null) continue;
                if (r.groupId == g.id) { already++; continue; }
                if (!Order.groups().isSecretGroupOf(r.groupId, p.getUUID())) { notYours++; continue; }
                move.add(pos);
            }
            if (notYours > 0) {
                p.sendSystemMessage(Msg.error(notYours + (notYours == 1 ? " selected block is" : " selected blocks are")
                    + " reinforced by a group other than your private one, so nothing was assigned. Only blocks reinforced by you alone can be moved."));
                return 0;
            }
            for (BlockPos pos : move) {
                Reinforcements.get(level, pos).groupId = g.id;
                Reinforcements.changed(level, pos);
            }
            s.selection.clear();
            s.groupId = g.id;
            p.sendSystemMessage(Msg.ok("Assigned " + move.size() + " reinforced blocks to " + shown + "."
                + (already > 0 ? " " + already + " already belonged to it." : "") + " New reinforcements also go to " + shown + "."));
            return Math.max(1, move.size());
        }
        s.groupId = g.id;
        p.sendSystemMessage(Msg.ok("You now reinforce to " + shown + "."));
        return 1;
    }

    /** /build area: toggles corner mode. Empty-hand clicks set two corners; the box between them is selected. */
    private static int toggleCorners(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = player(c);
        BuildSession s = ReinforcementLogic.session(p);
        s.cornerMode = !s.cornerMode;
        s.nextIsA = true;
        if (s.cornerMode) {
            s.handMode = true;
            p.sendSystemMessage(Msg.ok("Area mode on. With an empty hand, left-click one corner, then the opposite corner (at least 3x3)."
                + " /build area up|down <blocks> stretches it. /bc reinforces, /ba <group> assigns. /build area again turns it off."));
        } else {
            s.cornerA = s.cornerB = null;
            p.sendSystemMessage(Msg.info("Area mode off: clicks select single blocks again."));
        }
        return 1;
    }

    static void corner(ServerPlayer p, ServerLevel level, BlockPos pos) {
        BuildSession s = ReinforcementLogic.session(p);
        if (s.selectionLevel != null && s.selectionLevel != level.dimension()) {
            s.selection.clear();
            s.cornerA = s.cornerB = null;
            s.nextIsA = true;
        }
        s.selectionLevel = level.dimension();
        BlockPos b = pos.immutable();
        level.sendParticles(ParticleTypes.HAPPY_VILLAGER, b.getX() + 0.5, b.getY() + 1.1, b.getZ() + 0.5, 8, 0.3, 0.1, 0.3, 0);
        if (s.nextIsA) {
            s.cornerA = b;
            s.cornerB = null;
            s.nextIsA = false;
            Msg.actionBar(p, Msg.ok("Corner 1 set. Now left-click the opposite corner."));
            return;
        }
        int[] d = dims(s.cornerA, b);
        int big = 0;
        for (int v : d) if (v >= 3) big++;
        if (big < 2) {
            Msg.actionBar(p, Msg.error("The area must be at least 3x3 (" + d[0] + "x" + d[1] + "x" + d[2] + "). Pick another corner."));
            return;
        }
        s.cornerB = b;
        s.nextIsA = true;
        int n = selectBox(p, level, s);
        Msg.actionBar(p, Msg.ok("Area " + d[0] + "x" + d[1] + "x" + d[2] + ": " + n + " blocks selected" + materialNote(p, s) + ". /bc or /ba <group>"));
    }

    private static int[] dims(BlockPos a, BlockPos b) {
        return new int[] {Math.abs(a.getX() - b.getX()) + 1, Math.abs(a.getY() - b.getY()) + 1, Math.abs(a.getZ() - b.getZ()) + 1};
    }

    /** Replaces the selection with every reinforceable block in the corner box. */
    private static int selectBox(ServerPlayer p, ServerLevel level, BuildSession s) {
        s.selection.clear();
        int max = Reinforcements.config().handModeMaxSelection;
        BlockPos lo = new BlockPos(Math.min(s.cornerA.getX(), s.cornerB.getX()), Math.min(s.cornerA.getY(), s.cornerB.getY()), Math.min(s.cornerA.getZ(), s.cornerB.getZ()));
        BlockPos hi = new BlockPos(Math.max(s.cornerA.getX(), s.cornerB.getX()), Math.max(s.cornerA.getY(), s.cornerB.getY()), Math.max(s.cornerA.getZ(), s.cornerB.getZ()));
        for (BlockPos b : BlockPos.betweenClosed(lo, hi)) {
            if (s.selection.size() >= max) break;
            var state = level.getBlockState(b);
            if (state.isAir() || !Reinforcements.canReinforce(state)) continue;
            s.selection.add(Reinforcements.canonical(level, b, state).immutable());
        }
        return s.selection.size();
    }

    /** /build area up|down [blocks]: stretches the corner box up or down and reselects it. */
    private static int expandArea(CommandContext<CommandSourceStack> c, String dir, int blocks) throws CommandSyntaxException {
        ServerPlayer p = player(c);
        BuildSession s = ReinforcementLogic.session(p);
        if (s.cornerA == null || s.cornerB == null) {
            p.sendSystemMessage(Msg.error("Select an area first: /build area, then left-click two corners with an empty hand."));
            return 0;
        }
        if (s.selectionLevel != p.level().dimension()) {
            p.sendSystemMessage(Msg.error("Your area is in another dimension."));
            return 0;
        }
        boolean up = dir.equals("up");
        if (up == (s.cornerA.getY() >= s.cornerB.getY())) s.cornerA = s.cornerA.above(up ? blocks : -blocks);
        else s.cornerB = s.cornerB.above(up ? blocks : -blocks);
        int n = selectBox(p, p.level(), s);
        int[] d = dims(s.cornerA, s.cornerB);
        int max = Reinforcements.config().handModeMaxSelection;
        p.sendSystemMessage(Msg.ok("Area stretched " + blocks + " " + dir + " to " + d[0] + "x" + d[1] + "x" + d[2] + ": " + n + " blocks selected" + materialNote(p, s) + "."
            + (n >= max ? " (limit of " + max + " reached)" : "")));
        return Math.max(1, n);
    }

    private static int toggleBypass(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = player(c);
        BuildSession s = ReinforcementLogic.session(p);
        s.bypass = !ReinforcementLogic.bypassOn(p);
        p.sendSystemMessage(Msg.info("Bypass " + (s.bypass ? "on: you break your groups' reinforcements instantly." : "off: your own reinforcements take hits like anyone's.")
            + " /build bypass again switches it back."));
        Msg.actionBar(p, Msg.highlight("Bypass " + (s.bypass ? "on" : "off")));
        return 1;
    }

    private static int toggleInfo(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = player(c);
        BuildSession s = ReinforcementLogic.session(p);
        s.infoMode = !s.infoMode;
        p.sendSystemMessage(Msg.info("Info mode " + (s.infoMode ? "on: right-click blocks to see their reinforcement." : "off.")));
        return 1;
    }

    private static int status(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = player(c);
        BuildSession s = ReinforcementLogic.session(p);
        Group g = ReinforcementLogic.targetGroup(p);
        Tier t = s.tierId == null ? null : Reinforcements.tier(s.tierId);
        p.sendSystemMessage(Msg.highlight("Build status"));
        p.sendSystemMessage(Msg.info(" Material: " + (t == null ? "none" : t.name) + ", assigned to: " + ReinforcementLogic.groupName(g)));
        p.sendSystemMessage(Msg.info(" Build mode: " + (s.buildMode ? "on" : "off") + ", hand mode: " + (s.handMode ? "on (" + s.selection.size() + " selected)" : "off")
            + ", bypass: " + (ReinforcementLogic.bypassOn(p) ? "on" : "off")));
        p.sendSystemMessage(Msg.info(" With /bh on, left-click a block while holding a material to reinforce it."));
        return 1;
    }

    // ---------------------------------------------------------------- hand mode

    private static int toggleHand(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = player(c);
        BuildSession s = ReinforcementLogic.session(p);
        if (!s.handMode) {
            s.handMode = true;
            p.sendSystemMessage(Msg.ok("Hand mode on. Empty hand: left-click blocks to select them, then /bc to reinforce or /ba <group> to assign."
                + " Holding a material: left-click an unreinforced block to reinforce it with one. /bh again turns it off."));
        } else {
            s.handMode = false;
            s.cornerMode = false;
            s.cornerA = s.cornerB = null;
            s.nextIsA = true;
            s.selection.clear();
            p.sendSystemMessage(Msg.info("Hand mode off, selection cleared."));
        }
        return 1;
    }

    private static int clearHand(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = player(c);
        BuildSession bs = ReinforcementLogic.session(p);
        bs.selection.clear();
        bs.cornerA = bs.cornerB = null;
        bs.nextIsA = true;
        p.sendSystemMessage(Msg.info("Selection cleared."));
        return 1;
    }

    static void toggleSelection(ServerPlayer p, ServerLevel level, BlockPos pos) {
        BuildSession s = ReinforcementLogic.session(p);
        if (s.selectionLevel != null && s.selectionLevel != level.dimension()) {
            s.selection.clear();
        }
        s.selectionLevel = level.dimension();
        int max = Reinforcements.config().handModeMaxSelection;
        BlockPos c = Reinforcements.canonical(level, pos, level.getBlockState(pos)).immutable();
        if (s.selection.remove(c)) {
            Msg.actionBar(p, Msg.info("Deselected. " + s.selection.size() + " selected."));
            return;
        }
        if (!Reinforcements.canReinforce(level.getBlockState(c))) {
            Msg.actionBar(p, Msg.error("That block can't be reinforced."));
            return;
        }
        if (s.selection.size() >= max) {
            Msg.actionBar(p, Msg.error("Selection is at the limit of " + max + " blocks."));
            return;
        }
        s.selection.add(c);
        level.sendParticles(ParticleTypes.HAPPY_VILLAGER, c.getX() + 0.5, c.getY() + 1.1, c.getZ() + 0.5, 4, 0.25, 0.1, 0.25, 0);
        Msg.actionBar(p, Msg.ok(s.selection.size() + " selected" + materialNote(p, s) + ". /bc or /ba <group>"));
    }

    private static String materialNote(ServerPlayer p, BuildSession s) {
        Tier t = s.tierId == null ? null : Reinforcements.tier(s.tierId);
        Item item = t == null ? null : Reinforcements.item(t);
        if (item == null) return "";
        return " (" + (p.isCreative() ? "creative" : ReinforcementLogic.count(p, item) + " " + t.name) + " available)";
    }

    private static int confirmHand(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = player(c);
        BuildSession s = ReinforcementLogic.session(p);
        Tier t = s.tierId == null ? null : Reinforcements.tier(s.tierId);
        if (t == null) t = Reinforcements.tierForItem(p.getMainHandItem());
        if (s.selection.isEmpty()) {
            p.sendSystemMessage(Msg.error("Nothing selected. Turn on hand mode with /bh and left-click blocks with an empty hand."));
            return 0;
        }
        if (t == null) {
            p.sendSystemMessage(Msg.error("Choose a material first (/build material <material>) or hold one."));
            return 0;
        }
        if (s.selectionLevel != p.level().dimension()) {
            s.selection.clear();
            p.sendSystemMessage(Msg.error("Your selection was in another dimension and has been cleared."));
            return 0;
        }
        ServerLevel level = p.level();
        int done = 0, failed = 0, skipped = 0;
        for (BlockPos pos : s.selection) {
            Reinforcement existing = Reinforcements.get(level, pos);
            if (existing != null && existing.tier.equals(t.id) && existing.health >= t.hits) { skipped++; continue; }
            if (ReinforcementLogic.reinforce(p, level, pos, t, false)) done++;
            else failed++;
        }
        s.selection.clear();
        p.sendSystemMessage(Msg.ok("Reinforced " + done + " blocks with " + t.name + "." + (skipped > 0 ? " " + skipped + " were already reinforced." : "")
            + (failed > 0 ? " " + failed + " could not be reinforced (out of material, or another group's)." : "")));
        return done;
    }
}
