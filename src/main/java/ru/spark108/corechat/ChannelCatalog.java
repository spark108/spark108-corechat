package ru.spark108.corechat;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.PacketBuffer;
import org.apache.logging.log4j.LogManager;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Immutable snapshots, separate even in an integrated server. */
public final class ChannelCatalog {
    private static final int VERSION = 1;
    private static final int MAX_CUSTOM = 64;
    private static final int MAX_LABEL = 64;
    private static final Pattern ID = Pattern.compile("[a-z0-9][a-z0-9_.-]{0,31}");
    private static final ChannelCatalog DEFAULTS = new ChannelCatalog(Collections.emptyList());
    private static volatile ChannelCatalog client = DEFAULTS;
    private final Map<String, Channel> channels;
    private final List<Channel> custom;

    private ChannelCatalog(List<Channel> entries) {
        Map<String, Channel> index = builtins();
        for (Channel entry : entries) index.put(entry.id, entry);
        channels = Collections.unmodifiableMap(index);
        custom = Collections.unmodifiableList(new ArrayList<>(entries));
    }

    public static ChannelCatalog server() {
        SenderRules rules = SenderRules.current();
        return rules == null ? DEFAULTS : rules.catalog;
    }
    public static ChannelCatalog client() { return client; }
    public Collection<Channel> values() { return channels.values(); }

    /** Returns null for unknown IDs. */
    public Channel find(String id) { return channels.get(id); }

    /** Unknown and unconfigured channels always fall back to system. */
    public Channel resolve(String id) { return channels.getOrDefault(id, Channel.SYSTEM); }

    static void setClient(ChannelCatalog catalog) { client = catalog; }
    static void resetClient() { client = DEFAULTS; }

    private static Map<String, Channel> builtins() {
        Map<String, Channel> result = new LinkedHashMap<>();
        for (Channel c : Arrays.asList(Channel.SYSTEM, Channel.WORLD, Channel.LOCAL)) result.put(c.id, c);
        return result;
    }

    static ChannelCatalog from(Map<String, String> entries) {
        List<Channel> valid = new ArrayList<>();
        for (Map.Entry<String, String> entry : entries.entrySet()) {
            String id = entry.getKey();
            String label = entry.getValue().trim();
            if (valid.size() >= MAX_CUSTOM || !valid(id, label) || DEFAULTS.find(id) != null) {
                LogManager.getLogger("Spark108-CoreChat").warn("Skipping invalid or reserved channel '{}'", id);
                continue;
            }
            valid.add(new Channel(id, label));
        }
        return new ChannelCatalog(valid);
    }

    private static boolean valid(String id, String label) {
        if (!ID.matcher(id).matches() || "all".equals(id) || label.trim().isEmpty()
                || label.length() > MAX_LABEL) return false;
        for (int i = 0; i < label.length(); i++) {
            char c = label.charAt(i);
            if (Character.isISOControl(c) || c == '\u00a7') return false;
        }
        return true;
    }

    void write(ByteBuf buffer) throws IOException {
        PacketBuffer out = new PacketBuffer(buffer);
        out.writeByte(VERSION);
        out.writeByte(custom.size());
        for (Channel channel : custom) {
            out.writeStringToBuffer(channel.id);
            out.writeStringToBuffer(channel.label);
        }
    }

    static ChannelCatalog read(ByteBuf buffer) throws IOException {
        PacketBuffer in = new PacketBuffer(buffer);
        if (in.readUnsignedByte() != VERSION) throw new IOException("Unknown channel catalog version");
        int count = in.readUnsignedByte();
        if (count > MAX_CUSTOM) throw new IOException("Too many channels");
        List<Channel> valid = new ArrayList<>();
        Set<String> seen = new HashSet<>(builtins().keySet());
        for (int i = 0; i < count; i++) {
            String id = in.readStringFromBuffer(32);
            String label = in.readStringFromBuffer(MAX_LABEL);
            if (!valid(id, label) || !seen.add(id)) throw new IOException("Invalid channel descriptor");
            valid.add(new Channel(id, label));
        }
        if (in.isReadable()) throw new IOException("Unexpected trailing channel data");
        return new ChannelCatalog(valid);
    }
}
