package ru.spark108.corechat;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.util.IChatComponent;

import java.nio.charset.StandardCharsets;

/** Hooks for outgoing packet construction and the two JSON boundaries of S02PacketChat. */
public final class PacketCodec {
    private static final String FIELD = "corechat:channel";

    private PacketCodec() {}

    public static Channel capture(IChatComponent message) {
        return SenderRules.detect(message);
    }

    public static String encode(IChatComponent message, Channel detected) {
        String vanilla = IChatComponent.Serializer.func_150696_a(message);
        Channel channel = ChannelMessage.explicit(message);
        if (channel == null) channel = detected;
        if (channel == null || channel == Channel.SYSTEM) return vanilla;

        JsonElement element = new JsonParser().parse(vanilla);
        JsonObject root;
        if (element.isJsonObject()) {
            root = element.getAsJsonObject();
        } else if (element.isJsonPrimitive()) {
            // Vanilla optimizes an unstyled ChatComponentText to a bare string.
            root = new JsonObject();
            root.add("text", element);
        } else {
            return vanilla;
        }
        root.addProperty(FIELD, channel.id);
        String encoded = root.toString();
        // Metadata must never push a previously valid message over the 1.7.10 limit.
        return encoded.getBytes(StandardCharsets.UTF_8).length <= 32767 ? encoded : vanilla;
    }

    public static IChatComponent decode(String json) {
        // Vanilla ignores the additional member and produces the original component type.
        IChatComponent message = IChatComponent.Serializer.func_150699_a(json);
        if (message == null || !json.contains("\"" + FIELD + "\"")) return message;
        JsonElement root = new JsonParser().parse(json);
        if (!root.isJsonObject()) return message;
        JsonElement id = root.getAsJsonObject().get(FIELD);
        if (id == null || !id.isJsonPrimitive() || !id.getAsJsonPrimitive().isString()) return message;
        Channel channel = ChannelCatalog.client().find(id.getAsString());
        return channel == null ? message : ChannelMessage.mark(channel, message);
    }
}
