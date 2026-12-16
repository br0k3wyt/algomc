package net.algomc.reinforcement.fabric;

import net.algomc.reinforcement.logic.Reinforcement;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/** Lets other mods (snitches, shops) react when a block gains or loses its reinforcement. */
public final class ReinforcementEvents {
    private ReinforcementEvents() {}

    public interface Change {
        void onChange(Level level, BlockPos pos, Reinforcement r);
    }

    public static final Event<Change> ADDED = EventFactory.createArrayBacked(Change.class, ls -> (l, p, r) -> {
        for (Change c : ls) c.onChange(l, p, r);
    });

    public static final Event<Change> REMOVED = EventFactory.createArrayBacked(Change.class, ls -> (l, p, r) -> {
        for (Change c : ls) c.onChange(l, p, r);
    });
}
