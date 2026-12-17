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
    /** Corner mode (/build area): empty-hand clicks set corner A, then corner B; the box between them is selected. */
    public boolean cornerMode;
    public BlockPos cornerA, cornerB;
    /** True when the next corner click sets corner A. */
    public boolean nextIsA = true;
    public ResourceKey<Level> selectionLevel;
    public final Set<BlockPos> selection = new LinkedHashSet<>();
}
