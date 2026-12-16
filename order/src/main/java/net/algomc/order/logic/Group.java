package net.algomc.order.logic;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** A player group. Plain data; all rules live in {@link GroupManager}. */
public final class Group {
    public int id;
    public String name;
    public Integer parentId;
    public boolean personal;
    /** A hidden one-player group used as the default owner of a player's reinforcements. Never listed. */
    public boolean secret;
    /** Name colour (a Minecraft colour name such as "gold"), or null for the default. */
    public String color;
    public long createdAt;
    public boolean deleted;
    public long deletedAt;
    /** Last time any member was online while the group existed (kept so deleted/inactive groups can be judged). */
    public long lastActivity;
    public Map<UUID, Rank> members = new LinkedHashMap<>();
    public Map<UUID, Rank> invites = new LinkedHashMap<>();
    /** Groups this group has declared an alliance with. An alliance is mutual when both sides declared it. */
    public Set<Integer> allianceDeclarations = new LinkedHashSet<>();
    /** Per-permission override of which ranks (besides Owner) have it. Missing entries use the default. */
    public Map<String, Set<Rank>> permissions = new HashMap<>();

    /** The group's banner (an item saved as JSON), or null for a plain white banner. */
    public String banner;

    public Group() {}

    public Group(int id, String name, long now) {
        this.id = id;
        this.name = name;
        this.createdAt = now;
        this.lastActivity = now;
    }

    public UUID owner() {
        for (Map.Entry<UUID, Rank> e : members.entrySet()) {
            if (e.getValue() == Rank.OWNER) {
                return e.getKey();
            }
        }
        return null;
    }

    public Rank rankOf(UUID player) {
        return members.get(player);
    }
}
