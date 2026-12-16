package net.algomc.globalnet.logic;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Decides who sees a message and how. Every message is a channel message for its audience and, for
 * everyone else within the local radius, ordinary local chat (so group chat can be overheard).
 */
public final class ChatRouter {
    private ChatRouter() {}

    public enum Delivery { CHANNEL, LOCAL }

    public record Listener(UUID id, String dimension, double x, double y, double z, ChatProfile profile, boolean staff) {}

    public record Speaker(UUID id, String dimension, double x, double y, double z) {}

    /**
     * @param inChannel for GROUP: whether a listener may read that group's chat; ignored for other channels
     * @param overhearable whether people nearby hear this message as local chat
     */
    public static Map<UUID, Delivery> route(Speaker speaker, Channel channel, int groupId, List<Listener> listeners,
                                            Predicate<UUID> inChannel, double localRadius, boolean overhearable) {
        Map<UUID, Delivery> out = new LinkedHashMap<>();
        double r2 = localRadius * localRadius;
        String muteKey = channel == Channel.GROUP ? Channel.groupKey(groupId) : channel.muteKey();
        for (Listener l : listeners) {
            boolean self = l.id().equals(speaker.id());
            boolean near = l.dimension().equals(speaker.dimension())
                && sq(l.x() - speaker.x()) + sq(l.y() - speaker.y()) + sq(l.z() - speaker.z()) <= r2;
            boolean audience = switch (channel) {
                case NOTICES -> true;
                case GLOBAL -> true;
                case ADMIN -> l.staff();
                case LOCAL -> near;
                case GROUP -> inChannel.test(l.id());
            };
            if (self) {
                out.put(l.id(), Delivery.CHANNEL);
                continue;
            }
            if (audience && (channel == Channel.NOTICES || !l.profile().isMuted(muteKey))) {
                out.put(l.id(), channel == Channel.LOCAL ? Delivery.LOCAL : Delivery.CHANNEL);
            } else if (overhearable && near && channel != Channel.LOCAL && !l.profile().isMuted(Channel.LOCAL.muteKey())) {
                out.put(l.id(), Delivery.LOCAL);
            }
        }
        return out;
    }

    private static double sq(double v) {
        return v * v;
    }
}
