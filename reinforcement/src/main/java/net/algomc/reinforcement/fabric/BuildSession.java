package net.algomc.reinforcement.fabric;

import java.util.LinkedHashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/** Per-player /build state. Not persisted: build mode turns off on restart. */
public final class BuildSession {
    public boolean buildMode;
    public boolean handMode;
    public String tierId;
    /** Group to reinforce to; -1 means the player's private group. */
    public int groupId = -1;
    public Boolean bypass;
    public boolean infoMode;
    /** Hand-mode area brush: null = single blocks, else a wall patch going up or down from the clicked block. */
    public String areaDirection;
    public int areaWidth = 3;
    public int areaHeight = 3;
    public ResourceKey<Level> selectionLevel;
    public final Set<BlockPos> selection = new LinkedHashSet<>();
}
