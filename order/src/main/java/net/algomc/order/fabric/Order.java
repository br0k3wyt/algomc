package net.algomc.order.fabric;

import java.util.UUID;
import net.algomc.order.logic.Group;
import net.algomc.order.logic.GroupData;
import net.algomc.order.logic.GroupManager;

/** Static entry point other mods use to check groups and permissions. */
public final class Order {
    private static GroupManager manager = new GroupManager(new GroupData());

    private Order() {}

    public static GroupManager groups() {
        return manager;
    }

    static void set(GroupManager m) {
        manager = m;
    }

    public static boolean hasPermission(int groupId, UUID player, String permission) {
        return manager.hasPermission(groupId, player, permission);
    }

    public static Group group(int id) {
        return manager.get(id);
    }

    /** The group's display name in its chosen colour (aqua by default). */
    public static net.minecraft.network.chat.MutableComponent coloredName(Group g) {
        net.minecraft.ChatFormatting f = color(g);
        return net.minecraft.network.chat.Component.literal(manager.displayName(g))
            .withStyle(f == null ? net.minecraft.ChatFormatting.AQUA : f);
    }

    /** The group's chosen colour, or null for none. */
    public static net.minecraft.ChatFormatting color(Group g) {
        return g == null ? null : colorByName(g.color);
    }

    /** One of the 16 chat colours by name ("gold", "dark_red"...), or null. */
    public static net.minecraft.ChatFormatting colorByName(String name) {
        if (name == null) return null;
        for (net.minecraft.ChatFormatting f : net.minecraft.ChatFormatting.values()) {
            if (f.ordinal() < 16 && f.name().equalsIgnoreCase(name)) return f;
        }
        return null;
    }

    public static java.util.List<String> colorNames() {
        java.util.List<String> out = new java.util.ArrayList<>();
        for (net.minecraft.ChatFormatting f : net.minecraft.ChatFormatting.values()) if (f.ordinal() < 16) out.add(f.name().toLowerCase(java.util.Locale.ROOT));
        return out;
    }
}
