package net.algomc.banished.fabric;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.StringArgument;
import com.mojang.brigadier.context.CommandContext;
import java.util.UUID;
import net.algomc.banished.logic.EssenceBank;
import net.algomc.banished.logic.PearlClock;
import net.algomc.banished.logic.PearlLocation;
import net.algomc.banished.logic.Prisoner;
import net.algomc.core.util.Durations;
import net.algomc.core.util.Msg;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

final class BanishedCommands {
    private BanishedCommands() {}

    static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("banished")
            .executes(c -> info(c.getSource(), c.getSource().getPlayerOrException().getUUID(), true))
            .then(Commands.literal("gold").then(Commands.argument("days", IntegerArgument.integer(1)).executes(BanishedCommands::gold)))
            .then(Commands.literal("list").requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS)).executes(c -> {
                if (BanishedMod.data().prisoners.isEmpty()) c.getSource().sendSuccess(() -> Msg.info("Nobody is banished."), false);
                for (Prisoner p : BanishedMod.data().prisoners.values()) {
                    c.getSource().sendSuccess(() -> Msg.info(p.name + " by " + p.killerName + (p.freed ? " (freed, not back online yet)" : "")), false);
                }
                return 1;
            }))
            .then(Commands.literal("info").requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                .then(Commands.argument("player", StringArgument.word()).executes(c -> {
                    Prisoner p = byName(StringArgument.getString(c, "player"));
                    if (p == null) {
                        c.getSource().sendFailure(Msg.error("That player isn't banished."));
                        return 0;
                    }
                    return info(c.getSource(), p.player, false);
                })))
            .then(Commands.literal("free").requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                .then(Commands.argument("player", StringArgument.word()).executes(c -> {
                    Prisoner p = byName(StringArgument.getString(c, "player"));
                    if (p == null || p.freed) {
                        c.getSource().sendFailure(Msg.error("That player isn't banished."));
                        return 0;
                    }
                    BanishedMod.free(p, "An admin freed you.");
                    c.getSource().sendSuccess(() -> Msg.ok("Freed " + p.name + "."), true);
                    return 1;
                })))
            .then(Commands.literal("setessence").requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                .then(Commands.argument("player", StringArgument.word()).then(Commands.argument("essence", IntegerArgument.integer(1)).executes(c -> {
                    Prisoner p = byName(StringArgument.getString(c, "player"));
                    if (p == null || p.freed) {
                        c.getSource().sendFailure(Msg.error("That player isn't banished."));
                        return 0;
                    }
                    p.essence = IntegerArgument.getInteger(c, "essence");
                    c.getSource().sendSuccess(() -> Msg.ok(p.name + "'s pearl now holds " + (int) p.essence + " essence."), true);
                    return 1;
                })))));

        d.register(Commands.literal("essence")
            .executes(c -> {
                ServerPlayer p = c.getSource().getPlayerOrException();
                BanishedConfig cfg = BanishedMod.cfg();
                long now = System.currentTimeMillis();
                EssenceBank b = BanishedMod.bankEssence(p.getUUID(), now, BanishedMod.essencePaused(p.getUUID()));
                long next = b.millisToNext(now, (long) (cfg.essenceIntervalHours * 3_600_000L), cfg.essenceMaxUnclaimed);
                String when = BanishedMod.essencePaused(p.getUUID()) ? "Banished players earn none."
                    : next < 0 ? "Full: claim it, or new essence is lost." : "Next in " + Durations.format(next) + ".";
                p.sendSystemMessage(Msg.highlight("Player Essence: " + b.unclaimed + "/" + cfg.essenceMaxUnclaimed + " unclaimed. " + when));
                if (b.unclaimed > 0) p.sendSystemMessage(Msg.info("Type /essence claim to take it as items."));
                return 1;
            })
            .then(Commands.literal("claim").executes(c -> {
                ServerPlayer p = c.getSource().getPlayerOrException();
                long now = System.currentTimeMillis();
                EssenceBank b = BanishedMod.bankEssence(p.getUUID(), now, BanishedMod.essencePaused(p.getUUID()));
                int n = b.claimAll();
                if (n <= 0) {
                    p.sendSystemMessage(Msg.error("You have no essence to claim."));
                    return 0;
                }
                ItemStack stack = BanishedItems.makeEssence(n, now, BanishedMod.cfg());
                if (!p.getInventory().add(stack)) p.spawnAtLocation(p.level(), stack);
                p.sendSystemMessage(Msg.ok("Claimed " + n + " Player Essence. It spoils in " + (int) BanishedMod.cfg().essenceSpoilDays + " days."));
                BanishedMod.save();
                return n;
            })));
    }

    private static Prisoner byName(String name) {
        for (Prisoner p : BanishedMod.data().prisoners.values()) {
            if (p.name.equalsIgnoreCase(name)) return p;
        }
        return null;
    }

    private static int info(CommandSourceStack src, UUID player, boolean self) {
        Prisoner p = BanishedMod.data().prisoners.get(player);
        if (p == null || p.freed) {
            src.sendSuccess(() -> Msg.ok(self ? "You are not banished." : "Not banished."), false);
            return 0;
        }
        PearlClock.Settings s = BanishedMod.cfg().clock();
        long left = PearlClock.millisLeft(p.essence, p.servedMillis, s);
        double cap = PearlClock.capEssence(p.daysBanished(), p.capReductionDays, s);
        src.sendSuccess(() -> Component.literal((self ? "You were" : p.name + " was") + " banished by " + p.killerName).withStyle(ChatFormatting.DARK_PURPLE), false);
        src.sendSuccess(() -> Msg.info("Banished for " + Durations.format(p.servedMillis) + ". Essence: " + fmt(p.essence) + "/" + fmt(cap)
            + " (" + PearlClock.formatDhm(left) + " left at " + fmt(PearlClock.drainPerDay(p.daysBanished(), s)) + "/day)"), false);
        src.sendSuccess(() -> Msg.info("Pearl cap: " + fmt(PearlClock.capDays(p.capReductionDays, s)) + " days. You can still buy "
            + PearlClock.reducibleDays(p.capReductionDays, s) + " days off with /banished gold <days> (" + s.goldPerCapDay() + " gold ingots each)."), false);
        src.sendSuccess(() -> Msg.highlight("Pearl: " + describe(p.location)), false);
        return 1;
    }

    private static String describe(PearlLocation l) {
        String at = l.dimension == null ? "" : " at " + l.x + ", " + l.y + ", " + l.z + " (" + l.dimension.replace("minecraft:", "") + ")";
        return switch (l.kind) {
            case PLAYER -> {
                boolean online = l.holder != null && net.algomc.core.AlgoCore.server().getPlayerList().getPlayer(l.holder) != null;
                yield "held by " + l.holderName + (online ? " (online)" : " (offline)") + at;
            }
            case GROUND -> "on the ground" + at;
            case CONTAINER -> "in a " + (l.container == null ? "container" : l.container.toLowerCase()) + at;
            case ITEM_FRAME -> "in an item frame" + at;
            case UNKNOWN -> l.dimension == null ? "unknown" : "last seen" + at;
        };
    }

    private static int gold(CommandContext<CommandSourceStack> c) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        Prisoner pr = BanishedMod.data().prisoners.get(p.getUUID());
        if (pr == null || pr.freed) {
            p.sendSystemMessage(Msg.error("Only banished players can do that."));
            return 0;
        }
        if (p.level().dimension() != Level.NETHER) {
            p.sendSystemMessage(Msg.error("You can only do that in the Nether."));
            return 0;
        }
        PearlClock.Settings s = BanishedMod.cfg().clock();
        int days = Math.min(IntegerArgument.getInteger(c, "days"), PearlClock.reducibleDays(pr.capReductionDays, s));
        if (days <= 0) {
            p.sendSystemMessage(Msg.error("Your pearl's cap is already at the minimum."));
            return 0;
        }
        int cost = days * s.goldPerCapDay();
        Inventory inv = p.getInventory();
        if (inv.countItem(Items.GOLD_INGOT) < cost) {
            p.sendSystemMessage(Msg.error("That costs " + cost + " gold ingots."));
            return 0;
        }
        int left = cost;
        for (int i = 0; i < inv.getContainerSize() && left > 0; i++) {
            ItemStack st = inv.getItem(i);
            if (st.is(Items.GOLD_INGOT)) {
                int n = Math.min(left, st.getCount());
                st.shrink(n);
                left -= n;
            }
        }
        pr.capReductionDays += days;
        double cap = PearlClock.capEssence(pr.daysBanished(), pr.capReductionDays, s);
        if (pr.essence > cap) pr.essence = cap;
        p.sendSystemMessage(Msg.ok("Paid " + cost + " gold. Your pearl now holds at most " + fmt(PearlClock.capDays(pr.capReductionDays, s)) + " days."));
        BanishedMod.save();
        return 1;
    }

    static String fmt(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.format("%.1f", v);
    }
}
