package ru.spark108.corechat;

import net.minecraft.util.IChatComponent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.List;
import java.util.Map;

/** One consistent server-side snapshot for the catalog and all binding tables. */
final class SenderRules {
    private static final Logger LOG = LogManager.getLogger("Spark108-CoreChat");
    private static volatile SenderRules active;
    private enum Match { DEFAULT, MOD, PACKAGE, CLASS, METHOD }

    final ChannelCatalog catalog;
    private final ModOwners owners;
    private final boolean inspect, log;
    private final List<String> ignored;
    private final Map<String, Channel> methods, classes, packages, mods;

    SenderRules(ChannelCatalog catalog, ModOwners owners, boolean enabled, boolean log, List<String> ignored,
                Map<String, Channel> methods, Map<String, Channel> classes, Map<String, Channel> packages,
                Map<String, Channel> mods) {
        this.catalog = catalog;
        this.owners = owners;
        this.log = log;
        this.ignored = ignored;
        this.methods = methods;
        this.classes = classes;
        this.packages = packages;
        this.mods = mods;
        this.inspect = enabled && (log || !methods.isEmpty() || !classes.isEmpty()
                || !packages.isEmpty() || !mods.isEmpty());
    }

    static SenderRules current() { return active; }
    static void install(SenderRules rules) { active = rules; }

    static Channel detect(IChatComponent message) {
        SenderRules rules = active;
        if (rules == null || !rules.inspect || ChannelMessage.explicit(message) != null) return null;
        return rules.resolve(Thread.currentThread().getStackTrace());
    }

    Channel resolve(StackTraceElement[] trace) {
        StackTraceElement matched = null;
        StackTraceElement firstMod = null;
        StackTraceElement firstCaller = null;
        Channel result = Channel.SYSTEM;
        Match best = Match.DEFAULT;
        for (StackTraceElement frame : trace) {
            String name = frame.getClassName();
            if (skip(name)) continue;
            if (firstCaller == null) firstCaller = frame;
            // Only a more specific binding can displace an earlier (closer) frame.
            Channel channel = methods.isEmpty() ? null : methods.get(name + "#" + frame.getMethodName());
            if (channel != null) {
                matched = frame;
                result = channel;
                best = Match.METHOD;
                break;
            }
            if (best == Match.CLASS) continue;
            channel = classes.get(name);
            if (channel != null) {
                best = Match.CLASS;
            } else if (best != Match.PACKAGE && (channel = packageBinding(name)) != null) {
                best = Match.PACKAGE;
            } else if (best == Match.DEFAULT && (log || !mods.isEmpty())) {
                String id = owners.owner(name);
                if (id != null && firstMod == null) firstMod = frame;
                if (id == null || (channel = mods.get(id)) == null) continue;
                best = Match.MOD;
            } else {
                continue;
            }
            matched = frame;
            result = channel;
        }
        if (log) {
            StackTraceElement source = matched == null ? firstMod : matched;
            if (source == null) source = firstCaller;
            String mod = source == null ? null : owners.owner(source.getClassName());
            String caller = source == null ? "unknown" : source.getClassName() + "#" + source.getMethodName();
            LOG.info("mod={} caller={} rule={} channel={}", mod, caller, best, result.id);
        }
        return result;
    }

    private Channel packageBinding(String name) {
        if (packages.isEmpty()) return null;
        for (int i = name.lastIndexOf('.'); i > 0; i = name.lastIndexOf('.', i - 1)) {
            Channel channel = packages.get(name.substring(0, i));
            if (channel != null) return channel;
        }
        return null;
    }

    private boolean skip(String name) {
        if (name.startsWith("java.") || name.startsWith("javax.") || name.startsWith("sun.")
                || name.startsWith("jdk.") || name.startsWith("io.netty.")
                || name.startsWith("cpw.mods.fml.") || name.startsWith("net.minecraftforge.")
                || name.startsWith("net.minecraft.") || name.startsWith("ru.spark108.corechat.")) return true;
        for (String pkg : ignored) {
            if (name.startsWith(pkg) && name.length() > pkg.length() && name.charAt(pkg.length()) == '.') return true;
        }
        return false;
    }
}
