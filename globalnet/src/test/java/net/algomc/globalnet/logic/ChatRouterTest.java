package net.algomc.globalnet.logic;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ChatRouterTest {
    UUID speaker = UUID.randomUUID(), friendFar = UUID.randomUUID(), strangerNear = UUID.randomUUID(), strangerFar = UUID.randomUUID();
    ChatRouter.Speaker s = new ChatRouter.Speaker(speaker, "ow", 0, 64, 0);

    List<ChatRouter.Listener> listeners(ChatProfile nearProfile) {
        return List.of(
            new ChatRouter.Listener(speaker, "ow", 0, 64, 0, new ChatProfile(), false),
            new ChatRouter.Listener(friendFar, "ow", 5000, 64, 0, new ChatProfile(), false),
            new ChatRouter.Listener(strangerNear, "ow", 100, 64, 0, nearProfile, false),
            new ChatRouter.Listener(strangerFar, "ow", 300, 64, 0, new ChatProfile(), false));
    }

    @Test
    void groupChatIsGlobalForMembersAndOverheardNearby() {
        Map<UUID, ChatRouter.Delivery> r = ChatRouter.route(s, Channel.GROUP, 3, listeners(new ChatProfile()), Set.of(speaker, friendFar)::contains, 128, true);
        assertEquals(ChatRouter.Delivery.CHANNEL, r.get(friendFar));
        assertEquals(ChatRouter.Delivery.LOCAL, r.get(strangerNear));
        assertFalse(r.containsKey(strangerFar));
    }

    @Test
    void localStaysLocal() {
        Map<UUID, ChatRouter.Delivery> r = ChatRouter.route(s, Channel.LOCAL, -1, listeners(new ChatProfile()), u -> false, 128, true);
        assertEquals(ChatRouter.Delivery.LOCAL, r.get(strangerNear));
        assertFalse(r.containsKey(friendFar));
    }

    @Test
    void mutedGlobalStillHearsNearbyAsLocalButNoticesIgnoreMutes() {
        ChatProfile muted = new ChatProfile();
        muted.muted.add("global");
        muted.muted.add("local");
        Map<UUID, ChatRouter.Delivery> g = ChatRouter.route(s, Channel.GLOBAL, -1, listeners(muted), u -> false, 128, true);
        assertFalse(g.containsKey(strangerNear));
        assertEquals(ChatRouter.Delivery.CHANNEL, g.get(strangerFar));
        Map<UUID, ChatRouter.Delivery> n = ChatRouter.route(s, Channel.NOTICES, -1, listeners(muted), u -> false, 128, false);
        assertEquals(ChatRouter.Delivery.CHANNEL, n.get(strangerNear));
    }
}
