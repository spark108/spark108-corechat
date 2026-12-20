package ru.spark108.corechat;

import cpw.mods.fml.common.network.internal.FMLProxyPacket;
import com.google.common.collect.ImmutableMap;
import io.netty.buffer.Unpooled;
import net.minecraft.network.PacketBuffer;
import net.minecraft.network.play.server.S3FPacketCustomPayload;
import org.junit.*;
import java.io.IOException;

import static org.junit.Assert.*;

public class ChannelCatalogTest {
    @After public void cleanup() {
        ChannelCatalog.resetClient();
    }

    @Test
    public void reservedAndInvalidIdsCannotOverrideChannels() {
        ChannelCatalog catalog = ChannelCatalog.from(ImmutableMap.<String, String>builder()
                .put("trade", "Trade").put("world", "Fake").put("local", "Fake").put("system", "Fake")
                .put("all", "Fake").put("x", "").put("Upper", "Upper").put("bad id", "Bad").put("z", "§1Bad").build());
        assertEquals(4, catalog.values().size());
        assertSame(Channel.WORLD, catalog.find("world"));
        assertEquals("Trade", catalog.find("trade").label);
        assertSame(Channel.SYSTEM, catalog.resolve("missing"));
        assertNull(catalog.find("all"));
    }

    @Test
    public void catalogSurvivesActualFmlCustomPayloadAndDisconnect() throws Exception {
        ChannelCatalog server = ChannelCatalog.from(ImmutableMap.of("trade", "Торговля", "guild", "Гильдия"));
        FMLProxyPacket packet = ChannelSync.packet(server);
        PacketBuffer wire = new PacketBuffer(Unpooled.buffer());
        try {
            packet.toS3FPacket().writePacketData(wire);
            S3FPacketCustomPayload received = new S3FPacketCustomPayload();
            received.readPacketData(wire);
            assertEquals(0, wire.readableBytes());
            FMLProxyPacket proxy = new FMLProxyPacket(received);
            assertEquals(ChannelSync.NAME, proxy.channel());
            ChannelCatalog.setClient(ChannelCatalog.read(proxy.payload()));
            assertEquals("Торговля", ChannelCatalog.client().find("trade").label);
            assertEquals("Гильдия", ChannelCatalog.client().find("guild").label);
            ChannelCatalog.resetClient();
            assertNull(ChannelCatalog.client().find("trade"));
            assertNotNull(server.find("trade"));
        } finally {
            packet.payload().release();
            wire.release();
        }
    }

    @Test(expected = IOException.class)
    public void rejectsUnknownCatalogVersion() throws Exception {
        ChannelCatalog.read(Unpooled.wrappedBuffer(new byte[]{2, 0}));
    }

    @Test(expected = IOException.class)
    public void rejectsOversizeCatalog() throws Exception {
        ChannelCatalog.read(Unpooled.wrappedBuffer(new byte[]{1, 65}));
    }
}
