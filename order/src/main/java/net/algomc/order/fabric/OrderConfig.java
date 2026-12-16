package net.algomc.order.fabric;

public final class OrderConfig {
    /** Most non-personal groups one player can own. */
    public int maxGroupsOwned = 50;
    /** Give every player a group named after them on first join. Off: players make their own groups. */
    public boolean personalGroups = false;
}
