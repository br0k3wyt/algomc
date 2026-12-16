package net.algomc.globalnet.logic;

import java.util.LinkedHashSet;
import java.util.Set;

/** A player's saved chat settings. */
public final class ChatProfile {
    public Channel channel = null;
    public int groupId = -1;
    public Set<String> muted = new LinkedHashSet<>();

    public boolean isMuted(String key) {
        return muted != null && muted.contains(key);
    }
}
