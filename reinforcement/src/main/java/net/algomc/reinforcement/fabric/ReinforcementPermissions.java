package net.algomc.reinforcement.fabric;

import net.algomc.order.logic.PermissionDef;
import net.algomc.order.logic.PermissionRegistry;
import net.algomc.order.logic.Rank;

public final class ReinforcementPermissions {
    private ReinforcementPermissions() {}

    public static final PermissionDef REINFORCE = PermissionRegistry.register("reinforce.reinforce", "Reinforce",
        "Reinforce blocks to this group", Rank.MEMBER);
    public static final PermissionDef BYPASS = PermissionRegistry.register("reinforce.bypass", "Bypass",
        "Break this group's reinforced blocks instantly (with a chance to get the material back)", Rank.MOD);
    public static final PermissionDef CONTAINERS = PermissionRegistry.register("reinforce.containers", "Containers",
        "Open reinforced chests, furnaces, barrels and other containers", Rank.MEMBER);
    public static final PermissionDef DOORS = PermissionRegistry.register("reinforce.doors", "Doors",
        "Use reinforced doors, trapdoors and fence gates", Rank.MEMBER);
    public static final PermissionDef INFO = PermissionRegistry.register("reinforce.info", "Reinforcement info",
        "See the group and exact health of this group's reinforcements", Rank.MEMBER);

    public static void init() {}
}
