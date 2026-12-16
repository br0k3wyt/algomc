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
}
