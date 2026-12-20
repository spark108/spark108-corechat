package ru.spark108.corechat;

import com.google.common.collect.ImmutableMap;
import cpw.mods.fml.common.DummyModContainer;
import cpw.mods.fml.common.ModContainer;
import net.minecraft.util.ChatComponentText;
import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import ru.spark108.core.ConfigManager;
import ru.spark108.core.ConfigTestAccess;
import ru.spark108.core.ConfigurationSection;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.*;

public class SenderRulesTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    @After public void cleanup() {
        SenderRules.install(null);
    }

    private static ModContainer mod(String id, String pkg, File jar) {
        return new DummyModContainer() {
            @Override public String getModId() { return id; }
            @Override public List<String> getOwnedPackages() { return Collections.singletonList(pkg); }
            @Override public File getSource() { return jar; }
        };
    }

    private static ModOwners owners() {
        return ModOwners.index(Collections.singletonList(mod("TradeMod", "shop.delivery", null)));
    }

    static SenderRules rules(boolean enabled, List<String> ignored) {
        return new SenderRules(ChannelCatalog.server(), owners(), enabled, false, ignored,
                ImmutableMap.of("example.notifications.Notifier#nearby", Channel.LOCAL),
                ImmutableMap.of("example.notifications.Notifier", Channel.WORLD),
                ImmutableMap.of("example", Channel.SYSTEM, "example.notifications", Channel.LOCAL),
                ImmutableMap.of("TradeMod", Channel.WORLD));
    }

    private static StackTraceElement frame(String name, String method) {
        return new StackTraceElement(name, method, "Sender.java", 10);
    }

    private static Channel resolve(SenderRules rules, StackTraceElement... trace) {
        return rules.resolve(trace);
    }

    @Test
    public void specificityWinsAcrossStackAndPackagesMatchOnlyOnBoundaries() {
        SenderRules rules = rules(true, Collections.emptyList());
        StackTraceElement mod = frame("shop.delivery.Action", "send");
        StackTraceElement pkg = frame("example.notifications.child.Widget", "render");
        StackTraceElement type = frame("example.notifications.Notifier", "broadcast");
        StackTraceElement method = frame("example.notifications.Notifier", "nearby");
        assertSame(Channel.WORLD, resolve(rules, mod));
        assertSame(Channel.LOCAL, resolve(rules, mod, pkg));
        assertSame(Channel.WORLD, resolve(rules, mod, pkg, type));
        assertSame(Channel.LOCAL, resolve(rules, mod, pkg, type, method));
        assertSame(Channel.SYSTEM, resolve(rules, frame("example.notificationsExtra.Widget", "render")));
        assertSame(Channel.SYSTEM, resolve(rules, frame("other.Unknown", "nearby")));
        assertSame(Channel.SYSTEM, resolve(rules, mod, frame("example.Helper", "send")));
    }

    @Test
    public void ignoredWrappersDoNotStealTheSendersChannel() {
        SenderRules rules = rules(true, Collections.singletonList("example.notifications"));
        assertSame(Channel.WORLD, resolve(rules, frame("example.notifications.Notifier", "nearby"),
                frame("shop.delivery.Action", "send")));
    }

    @Test
    public void ambiguousPackagesUseActualCodeSourceAndAmbiguousJarsStayUnassigned() throws Exception {
        File jar = new File(ChatComponentText.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        String pkg = ChatComponentText.class.getPackage().getName();
        ModContainer first = mod("first", pkg, jar);
        ModContainer second = mod("second", pkg, folder.newFile("other.jar"));
        String name = ChatComponentText.class.getName();
        assertEquals("first", ModOwners.index(Arrays.asList(first, second)).owner(name));
        assertNull(ModOwners.index(Arrays.asList(first, mod("second", pkg, jar))).owner(name));
    }

    @Test
    public void liveCoreConfigUpdatesAllRulesAndRetainsLastValidStateOnFailedReload() throws Exception {
        Path directory = folder.getRoot().toPath();
        ConfigTestAccess.initialize(directory);
        ModOwners owners = owners();
        ConfigurationSection section = ChatConfig.register(s -> SenderRules.install(ChatConfig.read(s, owners)));
        SenderRules.install(ChatConfig.read(section, owners));
        assertSame(section, ConfigManager.get("corechat"));
        assertNull(PacketCodec.capture(new ChatComponentText("no bindings")));
        Path file = directory.resolve("spark108/corechat/config.json");
        assertTrue(Files.isRegularFile(file));
        Files.copy(Paths.get("examples/config.json"), file, StandardCopyOption.REPLACE_EXISTING);
        ConfigTestAccess.reload(section);
        SenderRules active = SenderRules.current();
        assertEquals("Торговля", ChannelCatalog.server().find("trade").label);
        assertEquals("trade", resolve(active, frame("shop.delivery.A", "send")).id);
        assertEquals("events", resolve(active, frame("example.market.events.News", "send")).id);
        String sale = "example.market.events.NearbySale";
        assertSame(Channel.LOCAL, resolve(active, frame(sale, "send")));
        assertSame(Channel.WORLD, resolve(active, frame(sale, "announceToAll")));
        assertSame(Channel.SYSTEM, resolve(active, frame(sale, "reportError")));

        ConfigTestAccess.set(section, "modBindings", "{\"TradeMod\":\"local\"}");
        assertSame(Channel.LOCAL, resolve(SenderRules.current(), frame("shop.delivery.A", "send")));
        ConfigTestAccess.set(section, "modBindings", "{\"TradeMod\":\"missing\"}");
        assertSame(Channel.SYSTEM, resolve(SenderRules.current(), frame("shop.delivery.A", "send")));
        ConfigTestAccess.set(section, "autoDetectSender", "false");
        assertNull(PacketCodec.capture(new ChatComponentText("disabled")));
        SenderRules previous = SenderRules.current();
        Files.write(file, Collections.singletonList("{\"channels\":123}"));
        try {
            ConfigTestAccess.reload(section);
            fail("Invalid field type must not be accepted");
        } catch (IOException expected) {
            assertSame(previous, SenderRules.current());
        }
    }
}
