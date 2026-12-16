package net.algomc.order.logic;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Every module registers its own permissions here at startup. */
public final class PermissionRegistry {
    private static final Map<String, PermissionDef> PERMISSIONS = new LinkedHashMap<>();

    private PermissionRegistry() {}

    public static synchronized PermissionDef register(String id, String name, String description, Rank defaultMinimum) {
        PermissionDef def = new PermissionDef(id, name, description, defaultMinimum);
        PERMISSIONS.put(id, def);
        return def;
    }

    public static synchronized PermissionDef get(String id) {
        return PERMISSIONS.get(id);
    }

    public static synchronized List<PermissionDef> all() {
        return Collections.unmodifiableList(new ArrayList<>(PERMISSIONS.values()));
    }

    // Order's own permissions.
    public static final PermissionDef INVITE = register("order.invite", "Invite", "Invite players as Member", Rank.MOD);
    public static final PermissionDef KICK = register("order.kick", "Kick", "Remove members of a lower rank", Rank.MOD);
    public static final PermissionDef PROMOTE = register("order.promote", "Promote", "Change ranks below your own and invite at those ranks", Rank.ADMIN);
    public static final PermissionDef PERMISSIONS_EDIT = register("order.permissions", "Edit permissions", "Change which ranks have which permissions", Rank.ADMIN);
    public static final PermissionDef SUBGROUPS = register("order.subgroups", "Sub-groups", "Create, add and remove sub-groups", Rank.ADMIN);
    public static final PermissionDef ALLIANCES = register("order.alliances", "Alliances", "Declare and end alliances", Rank.ADMIN);
    public static final PermissionDef RENAME = register("order.rename", "Rename", "Rename the group", Rank.ADMIN);
    public static final PermissionDef BANNER = register("order.banner", "Banner", "Set the group's banner", Rank.ADMIN);
    public static final PermissionDef COLOR = register("order.color", "Colour", "Set the group's name colour", Rank.ADMIN);
}
