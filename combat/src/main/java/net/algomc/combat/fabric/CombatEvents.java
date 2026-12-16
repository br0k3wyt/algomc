package net.algomc.combat.fabric;

import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

public final class CombatEvents {
    private CombatEvents() {}

    /** A logged-out player's copy was killed. Counts as killing the player (later used by Banished). */
    public interface CopyKilled {
        void onCopyKilled(UUID player, String name, ServerLevel level, Vec3 pos, DamageSource source, List<ItemStack> drops);
    }

    public static final Event<CopyKilled> COPY_KILLED = EventFactory.createArrayBacked(CopyKilled.class, ls -> (u, n, l, p, s, d) -> {
        for (CopyKilled c : ls) c.onCopyKilled(u, n, l, p, s, d);
    });

    /** Two players hit each other and are now in combat. */
    public interface Tagged {
        void onTagged(ServerPlayer attacker, ServerPlayer victim);
    }

    public static final Event<Tagged> TAGGED = EventFactory.createArrayBacked(Tagged.class, ls -> (a, v) -> {
        for (Tagged t : ls) t.onTagged(a, v);
    });
}
