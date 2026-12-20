package ru.spark108.corechat;

import com.google.common.io.ByteStreams;
import cpw.mods.fml.common.DummyModContainer;
import example.notifications.Notifier;
import io.netty.buffer.Unpooled;
import net.minecraft.event.ClickEvent;
import net.minecraft.event.HoverEvent;
import net.minecraft.network.Packet;
import net.minecraft.network.PacketBuffer;
import net.minecraft.network.play.server.S02PacketChat;
import net.minecraft.util.*;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import org.junit.*;
import ru.spark108.corechat.core.PacketTransformer;

import java.io.InputStream;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.*;

public class ChatTransportTest {
    private static Class<? extends Packet> patched;

    @BeforeClass
    public static void loadTransformedPacket() throws Exception {
        String name = S02PacketChat.class.getName();
        try (InputStream input = S02PacketChat.class.getResourceAsStream("S02PacketChat.class")) {
            byte[] vanilla = ByteStreams.toByteArray(input);
            PacketTransformer transformer = new PacketTransformer();
            assertSame(vanilla, transformer.transform("other", "other", vanilla));
            byte[] bytes = transformer.transform(name, name, vanilla);
            assertNotSame(vanilla, bytes);
            // Load a second copy, so both sides can independently use vanilla or patched packets.
            patched = new ClassLoader(ChatTransportTest.class.getClassLoader()) {
                Class<?> loadPacket() { return defineClass(name, bytes, 0, bytes.length); }
            }.loadPacket().asSubclass(Packet.class);
        }
    }

    @After
    public void cleanup() {
        SenderRules.install(null);
        ChannelCatalog.resetClient();
    }

    private IChatComponent send(IChatComponent message, boolean serverMod, boolean clientMod) throws Exception {
        Packet outgoing = serverMod ? patched.getConstructor(IChatComponent.class).newInstance(message)
                : new S02PacketChat(message);
        return transfer(outgoing, clientMod);
    }

    private IChatComponent transfer(Packet outgoing, boolean clientMod) throws Exception {
        Packet incoming = clientMod ? patched.newInstance() : new S02PacketChat();
        PacketBuffer buffer = new PacketBuffer(Unpooled.buffer());
        try {
            outgoing.writePacketData(buffer);
            incoming.readPacketData(buffer);
            assertEquals(0, buffer.readableBytes());
            return (IChatComponent) incoming.getClass().getMethod("func_148915_c").invoke(incoming);
        } finally {
            buffer.release();
        }
    }

    @Test
    public void capturesAtConstructionAndDoesNotContaminateReusedComponents() throws Exception {
        SenderRules.install(SenderRulesTest.rules(true, Collections.emptyList()));
        IChatComponent shared = new ChatComponentText("identical payload");
        Packet local = Notifier.nearby(patched, shared);
        Packet world = Notifier.broadcast(patched, shared);
        assertSame(Channel.SYSTEM, ChannelMessage.channelOf(shared));
        SenderRules.install(null);
        // The network writer can have a completely different stack and rule snapshot.
        assertSame(Channel.WORLD, ChannelMessage.channelOf(transfer(world, true)));
        assertSame(Channel.LOCAL, ChannelMessage.channelOf(transfer(local, true)));
        assertSame(Channel.SYSTEM, ChannelMessage.channelOf(transfer(world, false)));
        assertSame(Channel.SYSTEM, ChannelMessage.channelOf(transfer(Notifier.nearby(patched, shared), true)));
    }

    @Test
    public void explicitSystemAndOtherExplicitChannelsAlwaysWin() throws Exception {
        SenderRules.install(SenderRulesTest.rules(true, Collections.emptyList()));
        for (Channel channel : new Channel[]{Channel.SYSTEM, Channel.WORLD}) {
            IChatComponent marked = ChannelMessage.mark(channel, new ChatComponentText("test"));
            assertSame(channel, ChannelMessage.channelOf(transfer(Notifier.nearby(patched, marked), true)));
        }
        SenderRules.install(SenderRulesTest.rules(false, Collections.emptyList()));
        assertSame(Channel.SYSTEM, ChannelMessage.channelOf(
                transfer(Notifier.nearby(patched, new ChatComponentText("test")), true)));
    }

    @Test
    public void thirdPartyPacketsReceiveCustomChannelFromModAndPackageBindings() throws Exception {
        ChannelCatalog catalog = ChannelCatalog.from(Collections.singletonMap("events", "События"));
        ChannelCatalog.setClient(catalog);
        ModOwners owners = ModOwners.index(Collections.singletonList(new DummyModContainer() {
            @Override public String getModId() { return "NotifierMod"; }
            @Override public List<String> getOwnedPackages() { return Collections.singletonList("example.notifications"); }
        }));
        for (boolean byPackage : new boolean[]{true, false}) {
            SenderRules.install(new SenderRules(catalog, owners, true, true, Collections.emptyList(),
                    Collections.emptyMap(), Collections.emptyMap(),
                    byPackage ? Collections.singletonMap("example.notifications", catalog.find("events")) : Collections.emptyMap(),
                    Collections.singletonMap("NotifierMod", Channel.WORLD)));
            Packet packet = Notifier.broadcast(patched, new ChatComponentText("Same message"));
            Channel channel = ChannelMessage.channelOf(transfer(packet, true));
            assertEquals(byPackage ? "events" : "world", channel.id);
        }
    }

    @Test
    public void textAndVanillaTranslationsDoNotAssignChannels() throws Exception {
        for (String text : new String[] {"[Мир] A: hi", "§7[Рядом] §4Spark108: hi", "{\"corechat:channel\":\"world\"}"}) {
            IChatComponent message = new ChatComponentText(text);
            assertEquals(IChatComponent.Serializer.func_150696_a(message), PacketCodec.encode(message, null));
            assertSame(Channel.SYSTEM, ChannelMessage.channelOf(send(message, true, true)));
        }
        IChatComponent vanilla = new ChatComponentTranslation("chat.type.text", "A", "B");
        assertSame(Channel.SYSTEM, ChannelMessage.channelOf(send(vanilla, true, true)));
    }

    @Test
    public void identicalMessagesRetainDifferentChannelsThroughPacketsAndForge() throws Exception {
        IChatComponent message = new ChatComponentText("100% [Рядом] %s");
        IChatComponent world = send(ChannelMessage.copyFor(Channel.WORLD, message), true, true);
        IChatComponent local = send(ChannelMessage.copyFor(Channel.LOCAL, message), true, true);
        assertEquals(world, local);
        assertSame(Channel.WORLD, ChannelMessage.channelOf(new ClientChatReceivedEvent(world).message));
        assertSame(Channel.LOCAL, ChannelMessage.channelOf(local));
        assertSame(Channel.SYSTEM, ChannelMessage.channelOf(message));
    }

    @Test
    public void unmodifiedPeerOnEitherSideKeepsOriginalComponent() throws Exception {
        for (IChatComponent component : new IChatComponent[] {
                new ChatComponentText("Привет"), new ChatComponentTranslation("chat.type.text", "A", "B")}) {
            ChannelMessage.mark(Channel.WORLD, component);
            for (boolean serverMod : new boolean[]{true, false}) {
                IChatComponent received = send(component, serverMod, !serverMod);
                assertEquals(component.getClass(), received.getClass());
                assertEquals(IChatComponent.Serializer.func_150696_a(component),
                        IChatComponent.Serializer.func_150696_a(received));
                assertSame(Channel.SYSTEM, ChannelMessage.channelOf(received));
            }
        }
    }

    @Test
    public void preservesFormattingClicksHoverAndSubcomponents() throws Exception {
        IChatComponent message = new ChatComponentText("Игрок ");
        IChatComponent item = new ChatComponentText("Предмет");
        item.setChatStyle(new ChatStyle().setColor(EnumChatFormatting.GOLD)
                .setChatClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, "/msg Name "))
                .setChatHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_ITEM, new ChatComponentText("{id:1}"))));
        message.appendSibling(item);
        String original = IChatComponent.Serializer.func_150696_a(message);
        for (boolean mod : new boolean[]{false, true}) {
            IChatComponent received = send(ChannelMessage.copyFor(Channel.WORLD, message), true, mod);
            assertEquals(original, IChatComponent.Serializer.func_150696_a(received));
            assertEquals(mod ? Channel.WORLD : Channel.SYSTEM, ChannelMessage.channelOf(received));
            assertEquals(message.getFormattedText(), received.getFormattedText());
        }
    }

    @Test
    public void customChannelRequiresCatalogAndUnknownIdsBecomeSystem() throws Exception {
        ChannelCatalog catalog = ChannelCatalog.from(Collections.singletonMap("trade", "Торговля"));
        IChatComponent trade = ChannelMessage.mark(catalog.resolve("trade"), new ChatComponentText("A"));
        assertSame(Channel.SYSTEM, ChannelMessage.channelOf(send(trade, true, true)));
        ChannelCatalog.setClient(catalog);
        assertEquals("trade", ChannelMessage.channelOf(send(trade, true, true)).id);
        for (String value : new String[]{"\"all\"", "\"unknown\"", "42", "{}", "null"}) {
            assertSame(Channel.SYSTEM, ChannelMessage.channelOf(
                    PacketCodec.decode("{\"text\":\"x\",\"corechat:channel\":" + value + "}")));
        }
        assertSame(Channel.SYSTEM, ChannelMessage.channelOf(PacketCodec.decode(
                "{\"text\":\"x\",\"extra\":[{\"text\":\"y\",\"corechat:channel\":\"world\"}]}")));
    }

    @Test
    public void veryLongChatFallsBackWithoutTruncation() throws Exception {
        char[] chars = new char[32760];
        Arrays.fill(chars, 'x');
        IChatComponent large = ChannelMessage.mark(Channel.WORLD, new ChatComponentText(new String(chars)));
        IChatComponent received = send(large, true, true);
        assertSame(Channel.SYSTEM, ChannelMessage.channelOf(received));
        assertEquals(large.getUnformattedText(), received.getUnformattedText());
    }

    @Test(expected = IllegalArgumentException.class)
    public void cannotChangeChannelOfQueuedBroadcast() {
        ChannelMessage.mark(Channel.LOCAL, ChannelMessage.mark(Channel.WORLD, new ChatComponentText("x")));
    }
}
