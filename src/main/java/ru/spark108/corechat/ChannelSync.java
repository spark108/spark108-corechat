package ru.spark108.corechat;

import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.common.network.FMLEventChannel;
import cpw.mods.fml.common.network.FMLNetworkEvent;
import cpw.mods.fml.common.network.internal.FMLProxyPacket;
import cpw.mods.fml.relauncher.Side;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.util.AttributeKey;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import org.apache.logging.log4j.LogManager;

import java.io.IOException;

/** Send the catalog at login and on reload only to clients advertising the FML channel. */
public final class ChannelSync {
    static final String NAME = "CoreChat|1";
    private static final AttributeKey<Boolean> SUPPORTED = new AttributeKey<>("corechat:registered");
    private final FMLEventChannel network;
    private volatile boolean dirty;

    ChannelSync(FMLEventChannel network) {
        this.network = network;
        network.register(this);
    }

    @SubscribeEvent
    public void registration(FMLNetworkEvent.CustomPacketRegistrationEvent<?> event) {
        if (event.side == Side.SERVER && event.registrations.contains(NAME)) {
            event.manager.channel().attr(SUPPORTED).set("REGISTER".equals(event.operation));
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.player instanceof EntityPlayerMP)) return;
        send((EntityPlayerMP) event.player);
    }

    void catalogChanged() {
        dirty = true;
    }

    @SubscribeEvent
    public void refresh(TickEvent.ServerTickEvent event) {
        if (!dirty || event.phase != TickEvent.Phase.END) return;
        dirty = false;
        for (Object player : MinecraftServer.getServer().getConfigurationManager().playerEntityList) {
            send((EntityPlayerMP) player);
        }
    }

    private void send(EntityPlayerMP player) {
        if (player.playerNetServerHandler == null) return;
        if (!Boolean.TRUE.equals(player.playerNetServerHandler.netManager.channel().attr(SUPPORTED).get())) return;
        try {
            network.sendTo(packet(ChannelCatalog.server()), player);
        } catch (IOException error) {
            LogManager.getLogger("Spark108CoreChat").warn("Could not send channel list", error);
        }
    }

    static FMLProxyPacket packet(ChannelCatalog catalog) throws IOException {
        ByteBuf buffer = Unpooled.buffer();
        try {
            catalog.write(buffer);
            // FML 1.7.10 sends the entire backing array via toS3FPacket().
            buffer.capacity(buffer.writerIndex());
            return new FMLProxyPacket(buffer, NAME);
        } catch (IOException | RuntimeException error) {
            buffer.release();
            throw error;
        }
    }

    @SubscribeEvent
    public void receive(FMLNetworkEvent.ClientCustomPacketEvent event) {
        if (!NAME.equals(event.packet.channel())) return;
        try {
            ChannelCatalog.setClient(ChannelCatalog.read(event.packet.payload()));
        } catch (IOException | RuntimeException error) {
            LogManager.getLogger("Spark108CoreChat").warn("Ignoring malformed channel list", error);
        }
    }

    @SubscribeEvent
    public void disconnect(FMLNetworkEvent.ClientDisconnectionFromServerEvent event) {
        ChannelCatalog.resetClient();
    }
}
