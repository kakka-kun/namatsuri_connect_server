package com.namatsuri.discordlink;

import com.namatsuri.discordlink.analytics.AnalyticsWebServer;
import com.namatsuri.discordlink.bridge.DiscordBridgeManager;
import com.namatsuri.discordlink.config.DiscordLinkConfig;
import com.namatsuri.discordlink.event.ServerEventHandler;
import com.namatsuri.discordlink.network.ServerVisualBridge;
import com.namatsuri.discordlink.start.EventStartManager;
import com.namatsuri.discordlink.tab.TabListManager;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Namatsuri Discord Link - NeoForge 1.21.1 サーバー側専用 MOD。
 */
@Mod(value = NamatsuriDiscordMod.MODID, dist = Dist.DEDICATED_SERVER)
public final class NamatsuriDiscordMod {
    public static final String MODID = "namatsuri_discord";

    public NamatsuriDiscordMod(IEventBus modEventBus, ModContainer modContainer) {
        modContainer.registerConfig(ModConfig.Type.COMMON, DiscordLinkConfig.SPEC);
        modEventBus.addListener(this::onConfigReloading);
        modEventBus.addListener(ServerVisualBridge::registerPayloads);
        NeoForge.EVENT_BUS.register(new ServerEventHandler());
    }

    private void onConfigReloading(ModConfigEvent.Reloading event) {
        if (event.getConfig().getSpec() == DiscordLinkConfig.SPEC) {
            DiscordBridgeManager.getInstance().onConfigReloaded();
            EventStartManager.getInstance().onConfigReloaded();
            TabListManager.getInstance().onConfigReloaded();
            AnalyticsWebServer.getInstance().restartIfNeeded();
        }
    }
}
