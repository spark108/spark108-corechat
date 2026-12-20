package ru.spark108.corechat;

import com.google.common.collect.MapMaker;
import net.minecraft.util.IChatComponent;

import java.util.Objects;
import java.util.concurrent.ConcurrentMap;

/**
 * Common-side API. Channel metadata belongs to the identity of the root component,
 * not to its text. Keys expire when the packet and chat history release the component.
 */
public final class ChannelMessage {
    private static final ConcurrentMap<IChatComponent, Channel> CHANNELS = new MapMaker().weakKeys().makeMap();

    private ChannelMessage() {}

    /** Use this for a component which is shared between multiple broadcasts. */
    public static IChatComponent copyFor(Channel channel, IChatComponent message) {
        return mark(channel, message.createCopy());
    }

    /** Tag a freshly created component before sending it. Never re-tag one already in use. */
    public static <T extends IChatComponent> T mark(Channel channel, T message) {
        Objects.requireNonNull(channel, "channel");
        Objects.requireNonNull(message, "message");
        Channel previous = CHANNELS.putIfAbsent(message, channel);
        if (previous != null && !previous.equals(channel)) {
            throw new IllegalArgumentException("Use copyFor() to send the same component to another channel");
        }
        return message;
    }

    public static Channel channelOf(IChatComponent message) {
        Channel channel = explicit(message);
        return channel == null ? Channel.SYSTEM : channel;
    }

    static Channel explicit(IChatComponent message) {
        return message == null ? null : CHANNELS.get(message);
    }
}
