package net.algomc.banished.fabric;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.StringArgument;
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
import net.minecraft.world.item.ItemStack;

final class BanishedCommands {
    private BanishedCommands() {}

    static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("banished")
            .executes(c -> info(c.getSource(), c.getSource().getPlayerOrException().getUUID(), true))
            .then(Commands.literal("self").requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS)).executes(c -> {
                ServerPlayer p = c.getSource().getPlayerOrException();
                Prisoner existing = BanishedMod.data().prisoners.get(p.getUUID());
                if (existing != null && !existing.freed) {
                    c.getSource().sendFailure(Msg.error("You are already banished. /banished free " + p.getGameProfile().name() + " to undo."));
                    return 0;
                }
                BanishedMod.banishSelf(p);
                c.getSource().sendSuccess(() -> Msg.ok("Banished yourself for testing. Your own pearl is in your inventory. /banished free "
                    + p.getGameProfile().name() + " ends it."), true);
                return 1;
            }))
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
                }))));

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
        src.sendSuccess(() -> Msg.info("Pearl cap: " + fmt(PearlClock.capDays(p.capReductionDays, s)) + " days."), false);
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

    static String fmt(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.format("%.1f", v);
    }
}
