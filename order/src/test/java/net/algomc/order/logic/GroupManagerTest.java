package net.algomc.order.logic;

import static org.junit.jupiter.api.Assertions.*;

import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class GroupManagerTest {
    UUID alice = UUID.randomUUID(), bob = UUID.randomUUID(), carol = UUID.randomUUID();
    GroupManager m;

    @BeforeEach
    void setUp() {
        m = new GroupManager(new GroupData());
        m.onJoin(alice, "Alice", 0);
        m.onJoin(bob, "Bob", 0);
        m.onJoin(carol, "Carol", 0);
    }

    @Test
    void noPersonalGroupsByDefault() {
        GroupManager fresh = new GroupManager(new GroupData());
        fresh.onJoin(alice, "Alice", 0);
        assertTrue(fresh.groupsOf(alice).isEmpty());
    }

    @Test
    void personalGroupsAreCreatedAndProtected() {
        GroupManager m = new GroupManager(new GroupData());
        m.personalGroups = true;
        m.onJoin(alice, "Alice", 0);
        Group g = m.personalGroup(alice);
        assertNotNull(g);
        assertTrue(g.personal);
        assertEquals(Rank.OWNER, g.rankOf(alice));
        assertFalse(m.delete(alice, g, 0).ok());
        assertFalse(m.leave(alice, g).ok());
    }

    @Test
    void namesAreUniqueIgnoringCase() {
        assertTrue(m.create(alice, "Rome", 0).ok());
        assertFalse(m.create(bob, "rome", 0).ok());
        assertFalse(m.create(bob, "bad name!", 0).ok());
    }

    @Test
    void inviteAcceptAndRanks() {
        m.create(alice, "Rome", 0);
        Group rome = m.byName("Rome");
        assertTrue(m.invite(alice, rome, bob, Rank.MOD).ok());
        assertTrue(m.accept(bob, rome, 0).ok());
        assertEquals(Rank.MOD, rome.rankOf(bob));
        // A mod can invite members but not promote or invite mods.
        assertTrue(m.invite(bob, rome, carol, Rank.MEMBER).ok());
        assertFalse(m.invite(bob, rome, carol, Rank.MOD).ok());
        m.accept(carol, rome, 0);
        assertFalse(m.setRank(bob, rome, carol, Rank.MOD).ok());
        assertTrue(m.setRank(alice, rome, carol, Rank.MOD).ok());
        // Nobody can kick someone of equal or higher rank.
        assertFalse(m.kick(bob, rome, carol).ok());
        assertFalse(m.kick(bob, rome, alice).ok());
        assertTrue(m.kick(alice, rome, carol).ok());
    }

    @Test
    void hierarchyGivesModsAndOwnersRightsButNotMembers() {
        m.create(alice, "Nation", 0);
        Group nation = m.byName("Nation");
        m.invite(alice, nation, bob, Rank.MEMBER);
        m.accept(bob, nation, 0);
        assertTrue(m.createSubgroup(alice, nation, "City", 0).ok());
        Group city = m.byName("City");
        m.transfer(alice, city, alice); // no-op guard
        assertEquals(Rank.OWNER, m.effectiveRank(city, alice));
        assertNull(m.effectiveRank(city, bob), "nation members get nothing in a city they aren't in");

        // Carol owns her own town and Alice owns the nation: Carol's town joins with Carol's consent.
        m.create(carol, "Town", 0);
        Group town = m.byName("Town");
        assertFalse(m.setParent(carol, town, nation).ok(), "needs sub-group permission in the parent");
        m.invite(alice, nation, carol, Rank.ADMIN);
        m.accept(carol, nation, 0);
        assertTrue(m.setParent(carol, town, nation).ok());
        assertEquals(Rank.ADMIN, m.effectiveRank(town, alice), "the nation owner counts as admin in sub-groups");
        assertFalse(m.setParent(alice, nation, town).ok(), "no cycles");
    }

    @Test
    void permissionsTogglePerRank() {
        m.create(alice, "Rome", 0);
        Group rome = m.byName("Rome");
        m.invite(alice, rome, bob, Rank.MEMBER);
        m.accept(bob, rome, 0);
        assertFalse(m.hasPermission(rome, bob, PermissionRegistry.INVITE.id()));
        assertTrue(m.setPermission(alice, rome, PermissionRegistry.INVITE.id(), Rank.MEMBER, true).ok());
        assertTrue(m.hasPermission(rome, bob, PermissionRegistry.INVITE.id()));
        assertFalse(m.setPermission(bob, rome, PermissionRegistry.INVITE.id(), Rank.MEMBER, false).ok());
        assertTrue(m.hasPermission(rome, alice, "anything.unknown"), "owners have every permission");
    }

    @Test
    void alliancesAreMutualAndInformational() {
        m.create(alice, "Ayy", 0);
        m.create(bob, "Bee", 0);
        Group a = m.byName("Ayy"), b = m.byName("Bee");
        assertTrue(m.declareAlliance(alice, a, b).ok());
        assertFalse(m.isAllied(a, b));
        assertTrue(m.declareAlliance(bob, b, a).ok());
        assertTrue(m.isAllied(a, b));
        assertNull(m.effectiveRank(b, alice), "alliances grant nothing");
    }

    @Test
    void deletingKeepsRecordAndFreesName() {
        m.create(alice, "Rome", 0);
        Group rome = m.byName("Rome");
        assertTrue(m.delete(alice, rome, 5).ok());
        assertTrue(rome.deleted);
        assertNull(m.byName("Rome"));
        assertTrue(m.create(bob, "Rome", 0).ok());
    }
}
