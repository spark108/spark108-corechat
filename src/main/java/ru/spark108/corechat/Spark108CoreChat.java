package ru.spark108.corechat;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;
import cpw.mods.fml.common.event.FMLServerAboutToStartEvent;
import cpw.mods.fml.common.event.FMLServerStoppedEvent;
import cpw.mods.fml.common.network.NetworkRegistry;
import ru.spark108.core.ConfigurationSection;

@Mod(modid = Spark108CoreChat.MOD_ID, name = "Spark108-CoreChat", version = "@VERSION@",
        acceptedMinecraftVersions = "[1.7.10]", acceptableRemoteVersions = "*",
        dependencies = "required-after:spark108core@[1.2,)")
public final class Spark108CoreChat {
    public static final String MOD_ID = "spark108corechat";
    private ConfigurationSection config;
    private ChannelSync sync;
    private ModOwners owners;

    @Mod.EventHandler
    public void init(FMLPreInitializationEvent event) {
        sync = new ChannelSync(NetworkRegistry.INSTANCE.newEventDrivenChannel(ChannelSync.NAME));
        FMLCommonHandler.instance().bus().register(sync);
    }

    @Mod.EventHandler
    public void start(FMLServerAboutToStartEvent event) {
        // Register once, only when this process hosts a logical server.
        if (config == null) config = ChatConfig.register(this::apply);
        owners = ModOwners.index(Loader.instance().getActiveModList());
        apply(config);
    }

    private void apply(ConfigurationSection section) {
        if (owners == null) return;
        boolean reloading = SenderRules.current() != null;
        SenderRules.install(ChatConfig.read(section, owners));
        if (reloading) sync.catalogChanged();
    }

    @Mod.EventHandler
    public void stop(FMLServerStoppedEvent event) {
        owners = null;
        SenderRules.install(null);
    }
}
