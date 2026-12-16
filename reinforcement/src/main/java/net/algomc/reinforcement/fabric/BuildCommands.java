package net.algomc.reinforcement.fabric;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.algomc.core.util.Msg;
import net.algomc.order.fabric.GroupCommands;
import net.algomc.order.fabric.Order;
import net.algomc.order.logic.Group;
import net.algomc.reinforcement.logic.Reinforcement;
import net.algomc.reinforcement.logic.Tier;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.commands.suggestions.SuggestionProviders;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;

/** /build: fortify mode, hand mode, material and group selection. */
public final class BuildCommands {
    private BuildCommands() {}

    private static final SuggestionProvider<CommandSourceStack> MATERIALS = SuggestionProviders.serverOnly((server, ctx, builder) -> {
        List<String> ids = new ArrayList<>();
        for (Tier t : Reinforcements.config().tiers) ids.add(t.id);
        return SuggestionContext.suggest(ids, builder);
    });

    public static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("build")
            .executes(c -> setBuild(c, null))
            .then(Commands.literal("enable").executes(c -> setBuild(c, true)))
            .then(Commands.literal("disable").executes(c -> setBuild(c, false)))
            .then(Commands.literal("material")
                .executes(BuildCommands::listMaterials)
                .then(Commands.argument("material", StringArgument.word()).suggests(MATERIALS).executes(BuildCommands::setMaterial)))
            .then(Commands.literal("group")
                .then(Commands.argument("group", StringArgument.word()).suggests(GroupCommands.MY_GROUPS).executes(BuildCommands::setGroup)))
            .then(Commands.literal("hand")
                .then(Commands.literal("enable").executes(c -> setHand(c, true)))
                .then(Commands.literal("disable").executes(c -> setHand(c, false)))
                .then(Commands.literal("confirm").executes(BuildCommands::confirmHand))
                .then(Commands.literal("clear").executes(BuildCommands::clearHand)))
            .then(Commands.literal("bypass").executes(BuildCommands::toggleBypass))
            .then(Commands.literal("info").executes(BuildCommands::toggleInfo))
            .then(Commands.literal("status").executes(BuildCommands::status))
        );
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
                + " for " + (g == null ? "?" : g.name) + "."));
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
        if (s.selection.size() > 0) trimSelection(p, s);
        p.sendSystemMessage(Msg.ok("Material set to " + t.name + " (" + t.hits + " hits)."
            + (t.allowedIn(Reinforcements.dimension(p.level())) ? "" : " It can't be used in this dimension.")));
        return 1;
    }

    private static int setGroup(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = player(c);
        String name = StringArgument.getString(c, "group");
        Group g = Order.groups().byName(name);
        if (g == null) {
            p.sendSystemMessage(Msg.error("No group called " + name + "."));
            return 0;
        }
        if (!Order.hasPermission(g.id, p.getUUID(), ReinforcementPermissions.REINFORCE.id())) {
            p.sendSystemMessage(Msg.error("You can't reinforce to " + g.name + "."));
            return 0;
        }
        ReinforcementLogic.session(p).groupId = g.id;
        p.sendSystemMessage(Msg.ok("You now reinforce to " + g.name + "."));
        return 1;
    }

    private static int toggleBypass(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = player(c);
        BuildSession s = ReinforcementLogic.session(p);
        s.bypass = !ReinforcementLogic.bypassOn(p);
        p.sendSystemMessage(Msg.info("Bypass " + (s.bypass ? "on: you break your groups' reinforcements instantly." : "off: your own reinforcements take hits like anyone's.")));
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
        p.sendSystemMessage(Msg.info(" Material: " + (t == null ? "none" : t.name) + ", group: " + (g == null ? "none" : g.name)));
        p.sendSystemMessage(Msg.info(" Build mode: " + (s.buildMode ? "on" : "off") + ", hand mode: " + (s.handMode ? "on (" + s.selection.size() + " selected)" : "off")
            + ", bypass: " + (ReinforcementLogic.bypassOn(p) ? "on" : "off")));
        p.sendSystemMessage(Msg.info(" Manual: sneak and punch a block while holding the material."));
        return 1;
    }

    // ---------------------------------------------------------------- hand mode

    private static int setHand(CommandContext<CommandSourceStack> c, boolean on) throws CommandSyntaxException {
        ServerPlayer p = player(c);
        BuildSession s = ReinforcementLogic.session(p);
        if (on) {
            if (s.tierId == null || Reinforcements.tier(s.tierId) == null) {
                p.sendSystemMessage(Msg.error("Choose a material first: /build material <material>"));
                return 0;
            }
            if (!p.getMainHandItem().isEmpty()) {
                p.sendSystemMessage(Msg.error("Hand mode needs an empty hand."));
                return 0;
            }
            s.handMode = true;
            p.sendSystemMessage(Msg.ok("Hand mode on. With an empty hand, click blocks to select them, then /build hand confirm."));
        } else {
            s.handMode = false;
            s.selection.clear();
            p.sendSystemMessage(Msg.info("Hand mode off, selection cleared."));
        }
        return 1;
    }

    private static int clearHand(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = player(c);
        ReinforcementLogic.session(p).selection.clear();
        p.sendSystemMessage(Msg.info("Selection cleared."));
        return 1;
    }

    private static void trimSelection(ServerPlayer p, BuildSession s) {
        Tier t = Reinforcements.tier(s.tierId);
        Item item = t == null ? null : Reinforcements.item(t);
        int max = item == null ? 0 : (p.isCreative() ? Integer.MAX_VALUE : ReinforcementLogic.count(p, item));
        Iterator<BlockPos> it = s.selection.iterator();
        int i = 0;
        while (it.hasNext()) {
            it.next();
            if (++i > max) it.remove();
        }
    }

    static void toggleSelection(ServerPlayer p, ServerLevel level, BlockPos pos) {
        BuildSession s = ReinforcementLogic.session(p);
        Tier t = s.tierId == null ? null : Reinforcements.tier(s.tierId);
        if (t == null) {
            Msg.actionBar(p, Msg.error("Choose a material first: /build material <material>"));
            return;
        }
        if (s.selectionLevel != null && s.selectionLevel != level.dimension()) {
            s.selection.clear();
        }
        s.selectionLevel = level.dimension();
        BlockPos c = Reinforcements.canonical(level, pos, level.getBlockState(pos)).immutable();
        if (s.selection.remove(c)) {
            Msg.actionBar(p, Msg.info("Deselected. " + s.selection.size() + " selected."));
            return;
        }
        if (!Reinforcements.canReinforce(level.getBlockState(c))) {
            Msg.actionBar(p, Msg.error("That block can't be reinforced."));
            return;
        }
        Reinforcement existing = Reinforcements.get(level, c);
        if (existing != null && existing.tier.equals(t.id) && existing.health >= t.hits) {
            Msg.actionBar(p, Msg.info("Already reinforced."));
            return;
        }
        Item item = Reinforcements.item(t);
        int have = item == null ? 0 : (p.isCreative() ? Integer.MAX_VALUE : ReinforcementLogic.count(p, item));
        int cap = Math.min(have, Reinforcements.config().handModeMaxSelection);
        if (s.selection.size() >= cap) {
            Msg.actionBar(p, Msg.error(s.selection.size() >= have
                ? "Selection stopped: you only have " + have + " " + t.name + ". Gather more to select more."
                : "Selection is at the limit of " + cap + " blocks."));
            return;
        }
        s.selection.add(c);
        level.sendParticles(ParticleTypes.HAPPY_VILLAGER, c.getX() + 0.5, c.getY() + 1.1, c.getZ() + 0.5, 4, 0.25, 0.1, 0.25, 0);
        Msg.actionBar(p, Msg.ok(s.selection.size() + " selected (" + have + " " + t.name + " available). /build hand confirm"));
    }

    private static int confirmHand(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = player(c);
        BuildSession s = ReinforcementLogic.session(p);
        Tier t = s.tierId == null ? null : Reinforcements.tier(s.tierId);
        if (t == null || s.selection.isEmpty()) {
            p.sendSystemMessage(Msg.error("Nothing selected."));
            return 0;
        }
        if (s.selectionLevel != p.level().dimension()) {
            s.selection.clear();
            p.sendSystemMessage(Msg.error("Your selection was in another dimension and has been cleared."));
            return 0;
        }
        ServerLevel level = p.level();
        int done = 0, failed = 0;
        for (BlockPos pos : s.selection) {
            if (ReinforcementLogic.reinforce(p, level, pos, t, false)) done++;
            else failed++;
        }
        s.selection.clear();
        p.sendSystemMessage(Msg.ok("Reinforced " + done + " blocks with " + t.name + "." + (failed > 0 ? " " + failed + " could not be reinforced." : "")));
        return done;
    }
}
