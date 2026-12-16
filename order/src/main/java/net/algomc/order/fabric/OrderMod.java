package net.algomc.order.fabric;

import java.nio.file.Path;
import net.algomc.core.AlgoCore;
import net.algomc.core.config.ConfigHandle;
import net.algomc.core.config.ConfigManager;
import net.algomc.core.data.JsonFiles;
import net.algomc.core.util.Msg;
import net.algomc.order.logic.Group;
import net.algomc.order.logic.GroupData;
import net.algomc.order.logic.GroupManager;
import net.algomc.order.logic.PermissionRegistry;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.level.ServerPlayer;

public final class OrderMod implements ModInitializer {
    public static ConfigHandle<OrderConfig> CONFIG;
    private static int ticks;

    private static Path file() {
        return AlgoCore.dataDir().resolve("order.json");
    }

    @Override
    public void onInitialize() {
        PermissionRegistry.all(); // force Order's own permissions to register first
        CONFIG = ConfigManager.register("order", OrderConfig.class, OrderConfig::new);
        CONFIG.onLoad(c -> {
            Order.groups().maxGroupsOwned = c.maxGroupsOwned;
            Order.groups().personalGroups = c.personalGroups;
        });

        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            GroupData data = JsonFiles.read(file(), GroupData.class, new GroupData());
            GroupManager m = new GroupManager(data);
            m.maxGroupsOwned = CONFIG.get().maxGroupsOwned;
            m.personalGroups = CONFIG.get().personalGroups;
            Order.set(m);
        });
        AlgoCore.registerSaver(() -> {
            if (AlgoCore.server() != null && Order.groups().isDirty()) {
                JsonFiles.write(file(), Order.groups().data());
                Order.groups().clearDirty();
            }
        });

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerPlayer player = handler.getPlayer();
            Order.groups().onJoin(player.getUUID(), player.getGameProfile().name(), System.currentTimeMillis());
            int invites = Order.groups().invitesFor(player.getUUID()).size();
            if (invites > 0) {
                player.sendSystemMessage(Msg.highlight("You have " + invites + " group invite(s). Open /group to answer."));
            }
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
            Order.groups().touch(handler.getPlayer().getUUID(), System.currentTimeMillis()));
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (++ticks % (20 * 60) == 0) {
                long now = System.currentTimeMillis();
                for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                    Order.groups().touch(p.getUUID(), now);
                }
            }
        });

        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, env) -> GroupCommands.register(dispatcher));
    }

    /** Sends a message to every online direct member of a group. */
    public static void notifyGroup(Group g, net.minecraft.network.chat.Component message) {
        if (AlgoCore.server() == null) return;
        for (ServerPlayer p : AlgoCore.server().getPlayerList().getPlayers()) {
            if (g.members.containsKey(p.getUUID())) {
                p.sendSystemMessage(message);
            }
        }
    }
}
