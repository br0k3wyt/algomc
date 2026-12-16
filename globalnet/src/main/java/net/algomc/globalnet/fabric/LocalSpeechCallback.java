package net.algomc.globalnet.fabric;

import net.algomc.globalnet.logic.Channel;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.server.level.ServerPlayer;

/** Fired for every player message that can be heard locally. Plugs will listen here. */
public interface LocalSpeechCallback {
    Event<LocalSpeechCallback> EVENT = EventFactory.createArrayBacked(LocalSpeechCallback.class, ls -> (p, c, g, m) -> {
        for (LocalSpeechCallback l : ls) l.onSpeech(p, c, g, m);
    });

    void onSpeech(ServerPlayer speaker, Channel channel, int groupId, String message);
}
