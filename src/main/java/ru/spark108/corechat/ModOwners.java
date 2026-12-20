package ru.spark108.corechat;

import cpw.mods.fml.common.ModContainer;
import org.apache.logging.log4j.LogManager;

import java.io.File;
import java.io.IOException;
import java.net.JarURLConnection;
import java.net.URI;
import java.net.URL;
import java.net.URISyntaxException;
import java.net.URLConnection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Forge indexes packages during discovery. Only ambiguous or missing entries need a resource lookup. */
final class ModOwners {
    private static final String UNKNOWN = "";
    private final Map<String, String> packages = new HashMap<>();
    private final Map<String, String> entryPoints = new HashMap<>();
    private final Map<URI, String> sources = new HashMap<>();
    private final Map<String, String> cache = new ConcurrentHashMap<>();

    private ModOwners() {}

    static ModOwners index(Iterable<ModContainer> mods) {
        ModOwners result = new ModOwners();
        for (ModContainer mod : mods) {
            try {
                result.include(mod);
            } catch (RuntimeException | LinkageError error) {
                LogManager.getLogger("Spark108-CoreChat").warn(
                        "Could not read sender metadata from " + mod.getClass().getName(), error);
            }
        }
        return result;
    }

    private void include(ModContainer mod) {
        String id = mod.getModId();
        if (id == null || id.isEmpty()) return;
        // Injected coremods can be immutable and still have a real source JAR.
        File source = mod.getSource();
        if (source != null) add(sources, source.toURI().normalize(), id);
        Object instance = mod.getMod();
        if (instance != null) add(entryPoints, instance.getClass().getName(), id);
        List<String> owned = mod.getOwnedPackages();
        if (owned != null) {
            for (String pkg : owned) add(packages, pkg, id);
        }
    }

    private static <K> void add(Map<K, String> map, K key, String id) {
        map.merge(key, id, (old, next) -> old.equals(next) ? old : UNKNOWN);
    }

    String owner(String className) {
        String id = cache.computeIfAbsent(className, this::find);
        return id.isEmpty() ? null : id;
    }

    private String find(String name) {
        String direct = entryPoints.get(name);
        if (direct != null && !direct.isEmpty()) return direct;
        int dot = name.lastIndexOf('.');
        String pkg = dot < 0 ? "" : name.substring(0, dot);
        String owner = packages.get(pkg);
        if (owner != null && !owner.isEmpty()) return owner;
        if (sources.isEmpty()) return UNKNOWN;
        // No Class.forName: stack inspection must not initialize or transform other mods.
        String resource = name.replace('.', '/') + ".class";
        try {
            URL url = ModOwners.class.getClassLoader().getResource(resource);
            if (url == null) return UNKNOWN;
            URI source;
            if ("jar".equals(url.getProtocol())) {
                URLConnection connection = url.openConnection();
                if (!(connection instanceof JarURLConnection)) return UNKNOWN;
                source = ((JarURLConnection) connection).getJarFileURL().toURI();
            } else if ("file".equals(url.getProtocol())) {
                File root = new File(url.toURI()).getParentFile();
                for (int i = 0; i < resource.length() && root != null; i++) {
                    if (resource.charAt(i) == '/') root = root.getParentFile();
                }
                if (root == null) return UNKNOWN;
                source = root.toURI();
            } else {
                return UNKNOWN;
            }
            return sources.getOrDefault(source.normalize(), UNKNOWN);
        } catch (IOException | URISyntaxException | IllegalArgumentException | SecurityException ignored) {
            return UNKNOWN;
        }
    }
}
