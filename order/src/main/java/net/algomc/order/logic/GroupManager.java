package net.algomc.order.logic;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * All group rules, independent of Minecraft. The Fabric layer turns player actions into calls here
 * and shows the returned {@link Result} messages.
 */
public final class GroupManager {
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_\\-]{2,24}");

    private GroupData data;
    private final Map<String, Integer> byName = new HashMap<>();
    private boolean dirty;
    public int maxGroupsOwned = 50;

    /** Give every player a group named after them on first join (off by default). */
    public boolean personalGroups = false;

    public GroupManager(GroupData data) {
        load(data);
    }

    public void load(GroupData data) {
        this.data = data;
        byName.clear();
        for (Group g : data.groups.values()) {
            if (g.members == null) g.members = new java.util.LinkedHashMap<>();
            if (g.invites == null) g.invites = new java.util.LinkedHashMap<>();
            if (g.allianceDeclarations == null) g.allianceDeclarations = new LinkedHashSet<>();
            if (g.permissions == null) g.permissions = new HashMap<>();
            if (!g.deleted && !g.secret) {
                byName.put(key(g.name), g.id);
            }
        }
    }

    public GroupData data() { return data; }
    public boolean isDirty() { return dirty; }
    public void clearDirty() { dirty = false; }
    private void markDirty() { dirty = true; }

    private static String key(String name) {
        return name.toLowerCase(Locale.ROOT);
    }

    // ---------------------------------------------------------------- lookups

    public Group get(int id) {
        return data.groups.get(id);
    }

    public Group byName(String name) {
        Integer id = byName.get(key(name));
        return id == null ? null : data.groups.get(id);
    }

    public Collection<Group> all() {
        return data.groups.values();
    }

    public PlayerRecord player(UUID uuid) {
        return data.players.get(uuid);
    }

    public PlayerRecord playerByName(String name) {
        for (PlayerRecord p : data.players.values()) {
            if (p.name != null && p.name.equalsIgnoreCase(name)) {
                return p;
            }
        }
        return null;
    }

    public String nameOf(UUID uuid) {
        PlayerRecord p = data.players.get(uuid);
        return p == null || p.name == null ? uuid.toString().substring(0, 8) : p.name;
    }

    public Group parent(Group g) {
        return g.parentId == null ? null : data.groups.get(g.parentId);
    }

    public List<Group> children(Group g) {
        List<Group> out = new ArrayList<>();
        for (Group c : data.groups.values()) {
            if (!c.deleted && c.parentId != null && c.parentId == g.id) {
                out.add(c);
            }
        }
        out.sort(Comparator.comparing(c -> key(c.name)));
        return out;
    }

    /** Groups the player is directly a member of. */
    public List<Group> groupsOf(UUID player) {
        List<Group> out = new ArrayList<>();
        for (Group g : data.groups.values()) {
            if (!g.deleted && !g.secret && g.members.containsKey(player)) {
                out.add(g);
            }
        }
        out.sort(Comparator.comparing((Group g) -> !g.personal).thenComparing(g -> key(g.name)));
        return out;
    }

    /** Groups the player can manage or use: direct memberships plus sub-groups reached through Mod+ rank in an ancestor. */
    public List<Group> visibleGroups(UUID player) {
        Set<Group> out = new LinkedHashSet<>(groupsOf(player));
        for (Group g : data.groups.values()) {
            if (!g.deleted && !g.secret && !out.contains(g) && effectiveRank(g, player) != null) {
                out.add(g);
            }
        }
        return new ArrayList<>(out);
    }

    public List<Group> invitesFor(UUID player) {
        List<Group> out = new ArrayList<>();
        for (Group g : data.groups.values()) {
            if (!g.deleted && g.invites.containsKey(player)) {
                out.add(g);
            }
        }
        return out;
    }

    // ---------------------------------------------------------------- ranks and permissions

    /**
     * Direct rank, or the rank inherited from an ancestor group. Only Mods and above of an ancestor inherit,
     * and an ancestor's Owner counts as Admin (only a group's own owner can delete or transfer it).
     */
    public Rank effectiveRank(Group g, UUID player) {
        if (g == null || g.deleted) return null;
        Rank best = g.members.get(player);
        Set<Integer> seen = new HashSet<>();
        seen.add(g.id);
        Group a = parent(g);
        while (a != null && !a.deleted && seen.add(a.id)) {
            Rank r = a.members.get(player);
            if (r != null && r.atLeast(Rank.MOD)) {
                Rank inherited = r == Rank.OWNER ? Rank.ADMIN : r;
                if (best == null || inherited.ordinal() > best.ordinal()) {
                    best = inherited;
                }
            }
            a = parent(a);
        }
        return best;
    }

    public boolean isMember(int groupId, UUID player) {
        return effectiveRank(get(groupId), player) != null;
    }

    public Set<Rank> ranksWith(Group g, String permissionId) {
        Set<Rank> override = g.permissions.get(permissionId);
        if (override != null) {
            return override;
        }
        PermissionDef def = PermissionRegistry.get(permissionId);
        Set<Rank> out = new LinkedHashSet<>();
        if (def != null) {
            for (Rank r : Rank.values()) {
                if (r != Rank.OWNER && r.atLeast(def.defaultMinimum())) {
                    out.add(r);
                }
            }
        }
        return out;
    }

    public boolean hasPermission(Group g, UUID player, String permissionId) {
        Rank rank = effectiveRank(g, player);
        if (rank == null) return false;
        if (rank == Rank.OWNER) return true;
        return ranksWith(g, permissionId).contains(rank);
    }

    public boolean hasPermission(int groupId, UUID player, String permissionId) {
        return hasPermission(get(groupId), player, permissionId);
    }

    // ---------------------------------------------------------------- players

    /** Called on join: records the name and makes sure the player has a personal group. */
    public PlayerRecord onJoin(UUID uuid, String name, long now) {
        PlayerRecord p = data.players.get(uuid);
        if (p == null) {
            p = new PlayerRecord(uuid, name, now);
            data.players.put(uuid, p);
        }
        p.name = name;
        touch(uuid, now);
        if (personalGroups) ensurePersonalGroup(p, now);
        markDirty();
        return p;
    }

    /** Marks the player (and every group they are in) as active now. */
    public void touch(UUID uuid, long now) {
        PlayerRecord p = data.players.get(uuid);
        if (p != null) p.lastSeen = now;
        for (Group g : data.groups.values()) {
            if (!g.deleted && g.members.containsKey(uuid)) {
                g.lastActivity = now;
            }
        }
        markDirty();
    }

    public Group personalGroup(UUID uuid) {
        PlayerRecord p = data.players.get(uuid);
        if (p == null) return null;
        Group g = get(p.personalGroupId);
        return g == null || g.deleted ? null : g;
    }

    /**
     * The player's hidden private group (only them, never listed or joinable), created on first use.
     * Returns null for a player who has never joined.
     */
    public Group secretGroup(UUID uuid, long now) {
        PlayerRecord p = data.players.get(uuid);
        if (p == null) return null;
        Group g = get(p.secretGroupId);
        if (g != null && !g.deleted && g.secret) return g;
        g = new Group(data.nextId++, "private-" + uuid.toString().substring(0, 8), now);
        g.secret = true;
        g.members.put(uuid, Rank.OWNER);
        data.groups.put(g.id, g);
        p.secretGroupId = g.id;
        markDirty();
        return g;
    }

    /** True if this is the given player's own private group. */
    public boolean isSecretGroupOf(int groupId, UUID uuid) {
        Group g = get(groupId);
        return g != null && g.secret && !g.deleted && g.members.size() == 1 && g.members.get(uuid) == Rank.OWNER;
    }

    /** The name to show players: private groups show as "Name (private)". */
    public String displayName(Group g) {
        if (g == null) return "?";
        if (g.secret) {
            UUID owner = g.owner();
            return (owner == null ? "?" : nameOf(owner)) + " (private)";
        }
        return g.name;
    }

    private void ensurePersonalGroup(PlayerRecord p, long now) {
        Group existing = get(p.personalGroupId);
        if (existing != null && !existing.deleted) {
            return;
        }
        String base = NAME.matcher(p.name).matches() ? p.name : "player";
        String name = base;
        int n = 1;
        while (byName(name) != null) {
            name = base + "_" + (n++);
        }
        Group g = newGroup(name, p.uuid, now);
        g.personal = true;
        p.personalGroupId = g.id;
    }

    private Group newGroup(String name, UUID owner, long now) {
        Group g = new Group(data.nextId++, name, now);
        g.members.put(owner, Rank.OWNER);
        data.groups.put(g.id, g);
        byName.put(key(name), g.id);
        markDirty();
        return g;
    }

    /** Milliseconds since anyone in the group was last online. */
    public long inactiveMillis(Group g, long now) {
        return Math.max(0, now - g.lastActivity);
    }

    // ---------------------------------------------------------------- actions

    private Result checkName(String name) {
        if (!NAME.matcher(name).matches()) {
            return Result.fail("Group names are 2-24 letters, numbers, _ or -.");
        }
        if (byName(name) != null) {
            return Result.fail("A group called " + name + " already exists.");
        }
        return null;
    }

    private long ownedCount(UUID player) {
        return data.groups.values().stream().filter(g -> !g.deleted && g.members.get(player) == Rank.OWNER).count();
    }

    public Result create(UUID creator, String name, long now) {
        Result bad = checkName(name);
        if (bad != null) return bad;
        if (ownedCount(creator) >= maxGroupsOwned) {
            return Result.fail("You already own " + maxGroupsOwned + " groups.");
        }
        newGroup(name, creator, now);
        return Result.ok("Created group " + name + ".");
    }

    public Result createSubgroup(UUID actor, Group parent, String name, long now) {
        if (!hasPermission(parent, actor, PermissionRegistry.SUBGROUPS.id())) {
            return Result.fail("You can't manage sub-groups of " + parent.name + ".");
        }
        Result bad = checkName(name);
        if (bad != null) return bad;
        Group g = newGroup(name, actor, now);
        g.parentId = parent.id;
        return Result.ok("Created " + name + " as a sub-group of " + parent.name + ".");
    }

    public Result setParent(UUID actor, Group child, Group parent) {
        if (child.members.get(actor) != Rank.OWNER) {
            return Result.fail("Only the owner of " + child.name + " can place it under another group.");
        }
        if (!hasPermission(parent, actor, PermissionRegistry.SUBGROUPS.id())) {
            return Result.fail("You need the sub-groups permission in " + parent.name + ".");
        }
        if (child.id == parent.id) {
            return Result.fail("A group can't contain itself.");
        }
        for (Group a = parent; a != null; a = parent(a)) {
            if (a.id == child.id) {
                return Result.fail(parent.name + " is already inside " + child.name + ".");
            }
        }
        child.parentId = parent.id;
        markDirty();
        return Result.ok(child.name + " is now a sub-group of " + parent.name + ".");
    }

    public Result removeParent(UUID actor, Group child) {
        Group parent = parent(child);
        if (parent == null) {
            return Result.fail(child.name + " has no parent group.");
        }
        if (child.members.get(actor) != Rank.OWNER && !hasPermission(parent, actor, PermissionRegistry.SUBGROUPS.id())) {
            return Result.fail("You can't remove " + child.name + " from " + parent.name + ".");
        }
        child.parentId = null;
        markDirty();
        return Result.ok(child.name + " is no longer a sub-group of " + parent.name + ".");
    }

    public Result invite(UUID actor, Group g, UUID target, Rank rank) {
        Rank actorRank = effectiveRank(g, actor);
        if (actorRank == null) return Result.fail("You aren't in " + g.name + ".");
        if (rank == Rank.OWNER) return Result.fail("Use transfer to hand over ownership.");
        if (g.members.containsKey(target)) return Result.fail(nameOf(target) + " is already in " + g.name + ".");
        if (rank == Rank.MEMBER) {
            if (!hasPermission(g, actor, PermissionRegistry.INVITE.id()) && !hasPermission(g, actor, PermissionRegistry.PROMOTE.id())) {
                return Result.fail("You can't invite players to " + g.name + ".");
            }
        } else {
            if (!hasPermission(g, actor, PermissionRegistry.PROMOTE.id()) || !(actorRank.ordinal() > rank.ordinal())) {
                return Result.fail("You can't invite players as " + rank.display() + ".");
            }
        }
        g.invites.put(target, rank);
        markDirty();
        return Result.ok("Invited " + nameOf(target) + " to " + g.name + " as " + rank.display() + ".");
    }

    public Result revokeInvite(UUID actor, Group g, UUID target) {
        if (!hasPermission(g, actor, PermissionRegistry.INVITE.id()) && !hasPermission(g, actor, PermissionRegistry.PROMOTE.id())) {
            return Result.fail("You can't manage invites for " + g.name + ".");
        }
        if (g.invites.remove(target) == null) return Result.fail("No invite for " + nameOf(target) + ".");
        markDirty();
        return Result.ok("Cancelled the invite for " + nameOf(target) + ".");
    }

    public Result accept(UUID player, Group g, long now) {
        Rank rank = g.invites.remove(player);
        if (rank == null || g.deleted) return Result.fail("You have no invite to that group.");
        g.members.put(player, rank);
        g.lastActivity = now;
        markDirty();
        return Result.ok("You joined " + g.name + " as " + rank.display() + ".");
    }

    public Result decline(UUID player, Group g) {
        if (g.invites.remove(player) == null) return Result.fail("You have no invite to that group.");
        markDirty();
        return Result.ok("Declined the invite to " + g.name + ".");
    }

    public Result kick(UUID actor, Group g, UUID target) {
        Rank targetRank = g.members.get(target);
        if (targetRank == null) return Result.fail(nameOf(target) + " isn't a direct member of " + g.name + ".");
        if (actor.equals(target)) return Result.fail("Use leave to leave a group.");
        Rank actorRank = effectiveRank(g, actor);
        if (actorRank == null || !hasPermission(g, actor, PermissionRegistry.KICK.id()) || actorRank.ordinal() <= targetRank.ordinal()) {
            return Result.fail("You can't remove " + nameOf(target) + " from " + g.name + ".");
        }
        g.members.remove(target);
        markDirty();
        return Result.ok("Removed " + nameOf(target) + " from " + g.name + ".");
    }

    public Result setRank(UUID actor, Group g, UUID target, Rank newRank) {
        Rank targetRank = g.members.get(target);
        if (targetRank == null) return Result.fail(nameOf(target) + " isn't a direct member of " + g.name + ".");
        if (newRank == Rank.OWNER) return Result.fail("Use transfer to hand over ownership.");
        if (targetRank == newRank) return Result.fail(nameOf(target) + " is already " + newRank.display() + ".");
        Rank actorRank = effectiveRank(g, actor);
        if (actorRank == null || !hasPermission(g, actor, PermissionRegistry.PROMOTE.id())
            || actorRank.ordinal() <= targetRank.ordinal() || actorRank.ordinal() <= newRank.ordinal()) {
            return Result.fail("You can't change " + nameOf(target) + "'s rank to " + newRank.display() + ".");
        }
        g.members.put(target, newRank);
        markDirty();
        return Result.ok(nameOf(target) + " is now " + newRank.display() + " of " + g.name + ".");
    }

    public Result transfer(UUID actor, Group g, UUID target) {
        if (g.members.get(actor) != Rank.OWNER) return Result.fail("Only the owner can transfer " + g.name + ".");
        if (!g.members.containsKey(target)) return Result.fail(nameOf(target) + " must be a member of " + g.name + " first.");
        if (g.personal) return Result.fail("Personal groups can't be transferred.");
        g.members.put(actor, Rank.ADMIN);
        g.members.put(target, Rank.OWNER);
        markDirty();
        return Result.ok(nameOf(target) + " now owns " + g.name + ".");
    }

    public Result leave(UUID player, Group g) {
        Rank rank = g.members.get(player);
        if (rank == null) return Result.fail("You aren't a direct member of " + g.name + ".");
        if (rank == Rank.OWNER) {
            return Result.fail(g.personal ? "You can't leave your personal group." : "Transfer ownership or delete " + g.name + " first.");
        }
        g.members.remove(player);
        markDirty();
        return Result.ok("You left " + g.name + ".");
    }

    public Result delete(UUID actor, Group g, long now) {
        if (g.members.get(actor) != Rank.OWNER) return Result.fail("Only the owner can delete " + g.name + ".");
        if (g.personal) return Result.fail("Your personal group can't be deleted.");
        g.deleted = true;
        g.deletedAt = now;
        g.invites.clear();
        byName.remove(key(g.name));
        for (Group c : data.groups.values()) {
            if (c.parentId != null && c.parentId == g.id) {
                c.parentId = null;
            }
            c.allianceDeclarations.remove(g.id);
        }
        markDirty();
        return Result.ok("Deleted " + g.name + ". Its reinforcements remain but are much weaker.");
    }

    public Result rename(UUID actor, Group g, String newName) {
        if (!hasPermission(g, actor, PermissionRegistry.RENAME.id())) return Result.fail("You can't rename " + g.name + ".");
        if (!newName.equalsIgnoreCase(g.name)) {
            Result bad = checkName(newName);
            if (bad != null) return bad;
        }
        byName.remove(key(g.name));
        String old = g.name;
        g.name = newName;
        byName.put(key(newName), g.id);
        markDirty();
        return Result.ok("Renamed " + old + " to " + newName + ".");
    }

    /** Sets the group's banner (saved item JSON, or null for plain). */
    public Result setBanner(UUID actor, Group g, String bannerJson) {
        if (!hasPermission(g, actor, PermissionRegistry.BANNER.id())) return Result.fail("You can't change " + g.name + "'s banner.");
        g.banner = bannerJson;
        markDirty();
        return Result.ok(bannerJson == null ? g.name + "'s banner is plain again." : g.name + " has a new banner.");
    }

    /** Sets the group's name colour (a colour name, or null for the default). */
    public Result setColor(UUID actor, Group g, String color) {
        if (g.secret) return Result.fail("That group can't be coloured.");
        if (!hasPermission(g, actor, PermissionRegistry.COLOR.id())) return Result.fail("You can't change " + g.name + "'s colour.");
        g.color = color;
        markDirty();
        return Result.ok(color == null ? g.name + " uses the default colour again." : g.name + " is now shown in " + color.replace('_', ' ') + ".");
    }

    public Result declareAlliance(UUID actor, Group g, Group other) {
        if (!hasPermission(g, actor, PermissionRegistry.ALLIANCES.id())) return Result.fail("You can't manage alliances for " + g.name + ".");
        if (g.id == other.id) return Result.fail("A group can't ally itself.");
        if (other.deleted) return Result.fail("That group no longer exists.");
        if (!g.allianceDeclarations.add(other.id)) return Result.fail(g.name + " already declared an alliance with " + other.name + ".");
        markDirty();
        return Result.ok(isAllied(g, other)
            ? g.name + " and " + other.name + " are now allied."
            : g.name + " declared an alliance with " + other.name + ". It becomes mutual when they declare it back.");
    }

    public Result endAlliance(UUID actor, Group g, Group other) {
        if (!hasPermission(g, actor, PermissionRegistry.ALLIANCES.id())) return Result.fail("You can't manage alliances for " + g.name + ".");
        if (!g.allianceDeclarations.remove(other.id)) return Result.fail(g.name + " has no alliance with " + other.name + ".");
        markDirty();
        return Result.ok(g.name + " ended its alliance with " + other.name + ".");
    }

    public boolean isAllied(Group a, Group b) {
        return a.allianceDeclarations.contains(b.id) && b.allianceDeclarations.contains(a.id);
    }

    public Result setPermission(UUID actor, Group g, String permissionId, Rank rank, boolean enabled) {
        if (!hasPermission(g, actor, PermissionRegistry.PERMISSIONS_EDIT.id())) return Result.fail("You can't edit permissions in " + g.name + ".");
        if (rank == Rank.OWNER) return Result.fail("Owners always have every permission.");
        Rank actorRank = effectiveRank(g, actor);
        if (actorRank != Rank.OWNER && rank.ordinal() >= actorRank.ordinal()) {
            return Result.fail("You can only change permissions for ranks below yours.");
        }
        Set<Rank> set = new LinkedHashSet<>(ranksWith(g, permissionId));
        if (enabled) set.add(rank); else set.remove(rank);
        g.permissions.put(permissionId, set);
        markDirty();
        PermissionDef def = PermissionRegistry.get(permissionId);
        return Result.ok((def == null ? permissionId : def.name()) + ": " + rank.display() + (enabled ? " allowed." : " denied."));
    }
}
