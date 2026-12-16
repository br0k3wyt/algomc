package net.algomc.core.util;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;

/** Small helpers so every module formats player feedback the same way. */
public final class Msg {
    private Msg() {}

    public static MutableComponent info(String text) {
        return Component.literal(text).withStyle(ChatFormatting.GRAY);
    }

    public static MutableComponent ok(String text) {
        return Component.literal(text).withStyle(ChatFormatting.GREEN);
    }

    public static MutableComponent error(String text) {
        return Component.literal(text).withStyle(ChatFormatting.RED);
    }

    public static MutableComponent highlight(String text) {
        return Component.literal(text).withStyle(ChatFormatting.YELLOW);
    }

    public static void send(ServerPlayer player, Component message) {
        player.sendSystemMessage(message);
    }

    public static void actionBar(ServerPlayer player, Component message) {
        player.sendOverlayMessage(message);
    }
}
