package ru.spark108.corechat;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import ru.spark108.core.ConfigManager;
import ru.spark108.core.ConfigurationSection;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** Spark108-Core owns the file and notifies us after /cmgr set, reset or reload. */
final class ChatConfig {
    private static final Logger LOG = LogManager.getLogger("Spark108-CoreChat");

    private ChatConfig() {}

    static ConfigurationSection register(Consumer<ConfigurationSection> onChange) {
        ConfigurationSection section = new ConfigurationSection("corechat")
                .add("channels", new JsonObject())
                .add("autoDetectSender", true)
                .add("logSenders", false)
                .add("methodBindings", new JsonObject())
                .add("classBindings", new JsonObject())
                .add("packageBindings", new JsonObject())
                .add("modBindings", new JsonObject())
                .add("ignoredPackages", new ArrayList<String>());
        section.addChangeListener(onChange);
        ConfigManager.register(section);
        return section;
    }

    static SenderRules read(ConfigurationSection section, ModOwners owners) {
        ChannelCatalog catalog = ChannelCatalog.from(strings(section, "channels"));
        List<String> ignored = new ArrayList<>();
        for (JsonElement entry : section.get("ignoredPackages").getAsJsonArray()) {
            if (isString(entry) && !entry.getAsString().trim().isEmpty()) {
                ignored.add(entry.getAsString().trim());
            } else {
                LOG.warn("Skipping invalid ignoredPackages entry");
            }
        }
        return new SenderRules(catalog, owners, section.get("autoDetectSender", Boolean.class),
                section.get("logSenders", Boolean.class), ignored,
                bindings(section, "methodBindings", catalog), bindings(section, "classBindings", catalog),
                bindings(section, "packageBindings", catalog), bindings(section, "modBindings", catalog));
    }

    private static Map<String, String> strings(ConfigurationSection section, String field) {
        Map<String, String> result = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> entry : section.get(field).getAsJsonObject().entrySet()) {
            String key = entry.getKey().trim();
            if (key.isEmpty() || !isString(entry.getValue())) {
                LOG.warn("Skipping invalid entry in {}: {}", field, key);
                continue;
            }
            result.put(key, entry.getValue().getAsString().trim());
        }
        return result;
    }

    private static boolean isString(JsonElement value) {
        return value.isJsonPrimitive() && value.getAsJsonPrimitive().isString();
    }

    private static Map<String, Channel> bindings(ConfigurationSection section, String field, ChannelCatalog catalog) {
        Map<String, Channel> result = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : strings(section, field).entrySet()) {
            String key = entry.getKey();
            int split = key.indexOf('#');
            if ("methodBindings".equals(field) &&
                    (split <= 0 || split != key.lastIndexOf('#') || split == key.length() - 1)) {
                LOG.warn("Invalid method binding '{}', expected package.Class#method", key);
                continue;
            }
            Channel channel = catalog.find(entry.getValue());
            if (channel == null) {
                LOG.warn("Ignoring {} entry '{}': no channel '{}'", field, key, entry.getValue());
                continue;
            }
            result.put(key, channel);
        }
        return result;
    }
}
