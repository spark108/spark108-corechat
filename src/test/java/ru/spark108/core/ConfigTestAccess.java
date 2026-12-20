package ru.spark108.core;

import java.io.IOException;
import java.nio.file.Path;

/** Exercise the package-level lifecycle used by Spark108-Core and its /cmgr command. */
public final class ConfigTestAccess {
    public static void initialize(Path root) {
        ConfigManager.initialize(root);
    }

    public static void reload(ConfigurationSection section) throws IOException {
        section.reload();
    }

    public static void set(ConfigurationSection section, String field, String json) throws IOException {
        section.set(field, json);
    }
}
