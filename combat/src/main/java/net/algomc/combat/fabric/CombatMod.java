package net.algomc.combat.fabric;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.algomc.combat.logic.CombatTracker;
import net.algomc.core.config.ConfigHandle;
import net.algomc.core.config.ConfigManager;
import net.algomc.core.util.Msg;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.phys.Vec3;

public final class CombatMod implements ModInitializer {
    public static ConfigHandle<CombatConfig> CONFIG;
    private static final CombatTracker TRACKER = new CombatTracker();
    private static final Map<UUID, PendingLogout> LOGOUTS = new HashMap<>();
    private static final Set<UUID> SAFE = new HashSet<>();
    private static int ticks;

    private record PendingLogout(Vec3 start, long finishAt) {}

    /** True while the player is combat tagged. */
    public static boolean inCombat(UUID player) {
        return TRACKER.isTagged(player, System.currentTimeMillis());
    }

    @Override
    public void onInitialize() {
        CONFIG = ConfigManager.register("combat", CombatConfig.class, CombatConfig::new);

        ServerLifecycleEvents.SERVER_STARTED.register(s -> LogoutCopies.load());
        ServerLifecycleEvents.SERVER_STOPPING.register(s -> LogoutCopies.removeAll());
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            // Copies never survive a restart.
            if (LogoutCopies.isCopy(entity) && !LogoutCopies.isActive(entity)) entity.discard();
        });

        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
            if (!(entity instanceof ServerPlayer victim)) return;
            if (LOGOUTS.remove(victim.getUUID()) != null) {
                victim.sendSystemMessage(Msg.error("Logout cancelled: you were hurt."));
            }
            if (source.getEntity() instanceof ServerPlayer attacker && attacker != victim) {
                boolean wasTagged = inCombat(victim.getUUID()) && inCombat(attacker.getUUID());
                TRACKER.tag(attacker.getUUID(), victim.getUUID(), System.currentTimeMillis(), CONFIG.get().combatTagSeconds * 1000L);
                LOGOUTS.remove(attacker.getUUID());
                if (!wasTagged) CombatEvents.TAGGED.invoker().onTagged(attacker, victim);
            }
        });

        ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
            if (entity instanceof Mannequin m && LogoutCopies.isCopy(m)) {
                LogoutCopies.onCopyDeath(m, source);
            }
            if (entity instanceof ServerPlayer p) TRACKER.clear(p.getUUID());
            return true;
        });

        ServerPlayConnectionEvents.JOIN.register((h, sender, server) -> LogoutCopies.onJoin(h.getPlayer()));
        ServerPlayConnectionEvents.DISCONNECT.register((h, server) -> {
            ServerPlayer p = h.getPlayer();
            UUID id = p.getUUID();
            LOGOUTS.remove(id);
            boolean safe = SAFE.remove(id);
            boolean tagged = inCombat(id);
            TRACKER.clear(id);
            if (safe || p.isCreative() || p.isSpectator() || !p.isAlive() || server.isStopped() || !server.isRunning()) return;
            int seconds = tagged ? CONFIG.get().combatLogoutCopySeconds : CONFIG.get().normalLogoutCopySeconds;
            if (seconds > 0) LogoutCopies.spawn(p, seconds * 1000L);
        });

        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (++ticks % 10 != 0) return;
            long now = System.currentTimeMillis();
            LogoutCopies.tick(now);
            for (UUID id : TRACKER.expire(now)) {
                ServerPlayer p = server.getPlayerList().getPlayer(id);
                if (p != null) Msg.actionBar(p, Msg.ok("You are no longer in combat."));
            }
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                long left = TRACKER.remaining(p.getUUID(), now);
                if (left > 0) {
                    Msg.actionBar(p, Component.literal("In combat: " + ((left + 999) / 1000) + "s").withStyle(ChatFormatting.RED));
                }
            }
            var it = LOGOUTS.entrySet().iterator();
            while (it.hasNext()) {
                var e = it.next();
                ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
                if (p == null) { it.remove(); continue; }
                if (p.position().distanceTo(e.getValue().start()) > CONFIG.get().safeLogoutMaxMove) {
                    it.remove();
                    p.sendSystemMessage(Msg.error("Logout cancelled: you moved."));
                    continue;
                }
                long left = e.getValue().finishAt() - now;
                if (left <= 0) {
                    it.remove();
                    SAFE.add(p.getUUID());
                    p.connection.disconnect(Component.literal("You logged out safely. No copy was left behind."));
                } else if (TRACKER.remaining(p.getUUID(), now) <= 0) {
                    Msg.actionBar(p, Msg.highlight("Logging out in " + ((left + 999) / 1000) + "s, don't move"));
                }
            }
        });

        CommandRegistrationCallback.EVENT.register((d, r, e) -> {
            d.register(Commands.literal("logout").executes(c -> {
                ServerPlayer p = c.getSource().getPlayerOrException();
                LOGOUTS.put(p.getUUID(), new PendingLogout(p.position(), System.currentTimeMillis() + CONFIG.get().safeLogoutSeconds * 1000L));
                p.sendSystemMessage(Msg.info("Stand still for " + CONFIG.get().safeLogoutSeconds + "s without being attacked to log out without leaving a copy."));
                return 1;
            }));
            d.register(Commands.literal("combat").executes(c -> {
                ServerPlayer p = c.getSource().getPlayerOrException();
                long left = TRACKER.remaining(p.getUUID(), System.currentTimeMillis());
                p.sendSystemMessage(left > 0 ? Msg.error("In combat for " + ((left + 999) / 1000) + "s more.") : Msg.ok("You are not in combat."));
                return 1;
            }));
        });
    }
}
