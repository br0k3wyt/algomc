package net.algomc.reinforcement.fabric;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/** Floating health text over a reinforced block that was just hit. Disappears a few seconds after the last hit. */
public final class HealthDisplays {
    public static final String TAG = "algomc_health_display";
    private static final Map<String, Shown> SHOWN = new HashMap<>();
    private static long tick;

    private record Shown(Display.TextDisplay entity, long until) {}

    private HealthDisplays() {}

    static void init() {
        ServerTickEvents.END_SERVER_TICK.register(s -> {
            tick++;
            if (tick % 5 != 0) return;
            Iterator<Shown> it = SHOWN.values().iterator();
            while (it.hasNext()) {
                Shown sh = it.next();
                if (tick >= sh.until() || !sh.entity().isAlive()) {
                    sh.entity().discard();
                    it.remove();
                }
            }
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(s -> {
            SHOWN.values().forEach(sh -> sh.entity().discard());
            SHOWN.clear();
        });
        // Leftovers from a crash never stay.
        ServerEntityEvents.ENTITY_LOAD.register((e, level) -> {
            if (e instanceof Display.TextDisplay && e.entityTags().contains(TAG) && SHOWN.values().stream().noneMatch(s -> s.entity() == e)) e.discard();
        });
    }

    /** The text currently floating over a block, or null. */
    public static Display.TextDisplay shownAt(ServerLevel level, BlockPos pos) {
        Shown sh = SHOWN.get(level.dimension().identifier() + "|" + pos.asLong());
        return sh == null || !sh.entity().isAlive() ? null : sh.entity();
    }

    /** Shows (or updates) the text over the block, on the side facing the player if the block above isn't free. */
    public static void show(ServerLevel level, BlockPos pos, Player viewer, Component text) {
        if (Reinforcements.config().healthDisplaySeconds <= 0) return;
        String key = level.dimension().identifier() + "|" + pos.asLong();
        long until = tick + Reinforcements.config().healthDisplaySeconds * 20L;
        Shown old = SHOWN.get(key);
        if (old != null && old.entity().isAlive()) {
            old.entity().setText(text);
            SHOWN.put(key, new Shown(old.entity(), until));
            return;
        }
        Vec3 at;
        if (level.getBlockState(pos.above()).isAir()) {
            at = Vec3.atBottomCenterOf(pos).add(0, 1.15, 0);
        } else {
            Vec3 c = Vec3.atCenterOf(pos);
            Vec3 toward = viewer == null ? new Vec3(0, 0, 1) : viewer.getEyePosition().subtract(c).normalize();
            at = c.add(toward.scale(0.8)).add(0, -0.1, 0);
        }
        Display.TextDisplay d = new Display.TextDisplay(EntityTypes.TEXT_DISPLAY, level);
        d.setPos(at.x, at.y, at.z);
        d.setBillboardConstraints(Display.BillboardConstraints.CENTER);
        d.setText(text);
        d.addTag(TAG);
        d.setNoGravity(true);
        // Clients only draw it within this many blocks (at the default entity distance setting).
        d.setViewRange((float) (Reinforcements.config().healthDisplayRange / 64.0));
        SHOWN.put(key, new Shown(d, until)); // before spawning, so the leftover cleanup doesn't remove it
        level.addFreshEntity(d);
    }
}
