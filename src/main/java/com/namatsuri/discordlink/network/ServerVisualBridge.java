package com.namatsuri.discordlink.network;

import com.namatsuri.discordlink.config.DiscordLinkConfig;
import com.namatsuri.discordlink.start.EventStartManager;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * オプショナル通信チャネルを登録し、クライアント側ビジュアルMOD導入者のみに演出パケットを送信するブリッジ。
 * クライアントMOD未導入のバニラプレイヤーには一切送信せず、安全にフォールバックします。
 */
public final class ServerVisualBridge {
    private ServerVisualBridge() {
    }

    public static void registerPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1").optional();
        registrar.playToClient(VisualTriggerPayload.TYPE, VisualTriggerPayload.STREAM_CODEC, (payload, ctx) -> {
        });
        registrar.playToClient(VisualHudStatePayload.TYPE, VisualHudStatePayload.STREAM_CODEC, (payload, ctx) -> {
        });
    }

    public static boolean hasVisualClient(ServerPlayer player) {
        if (!DiscordLinkConfig.SPEC.isLoaded() || !DiscordLinkConfig.INSTANCE.visualBridgeEnabled.get()) {
            return false;
        }
        if (player == null || player.connection == null) {
            return false;
        }
        try {
            return player.connection.hasChannel(VisualTriggerPayload.TYPE);
        } catch (Exception e) {
            return false;
        }
    }

    public static boolean shouldHideVanillaHudFor(ServerPlayer player) {
        return hasVisualClient(player) && DiscordLinkConfig.INSTANCE.visualBridgeHideVanillaHudForModdedClients.get();
    }

    public static void sendTrigger(ServerPlayer player, VisualTriggerPayload payload) {
        if (!hasVisualClient(player) || payload == null) {
            return;
        }
        PacketDistributor.sendToPlayer(player, payload);
    }

    public static void sendHudState(ServerPlayer player, VisualHudStatePayload payload) {
        if (!DiscordLinkConfig.SPEC.isLoaded() || !DiscordLinkConfig.INSTANCE.visualBridgeEnabled.get()) {
            return;
        }
        if (player == null || player.connection == null || payload == null) {
            return;
        }
        try {
            if (player.connection.hasChannel(VisualHudStatePayload.TYPE)) {
                PacketDistributor.sendToPlayer(player, payload);
            }
        } catch (Exception ignored) {
        }
    }

    public static void triggerStartEvent(ServerPlayer player) {
        DiscordLinkConfig cfg = DiscordLinkConfig.INSTANCE;
        int accent = DiscordLinkConfig.parseHexColor(cfg.visualBridgeAccentColorHex.get(), 0xFFD700);
        String dayLabel = EventStartManager.getInstance().getCurrentDayLabel();
        sendTrigger(player, new VisualTriggerPayload(
                VisualTriggerPayload.EVENT_START,
                "&6&l" + dayLabel,
                "&eようこそ　マイクラ交流会へ！",
                cfg.visualBridgeStartBannerDurationTicks.get(),
                accent,
                cfg.startPlaySound.get()
        ));
    }

    public static void triggerTeleportFlash(ServerPlayer player) {
        DiscordLinkConfig cfg = DiscordLinkConfig.INSTANCE;
        int accent = DiscordLinkConfig.parseHexColor(cfg.visualBridgeAccentColorHex.get(), 0xFFD700);
        sendTrigger(player, new VisualTriggerPayload(
                VisualTriggerPayload.EVENT_TELEPORT_FLASH,
                "",
                "",
                cfg.visualBridgeTeleportFlashDurationTicks.get(),
                accent,
                true
        ));
    }

    public static void triggerWelcome(ServerPlayer player, boolean firstJoin) {
        DiscordLinkConfig cfg = DiscordLinkConfig.INSTANCE;
        int accent = DiscordLinkConfig.parseHexColor(cfg.visualBridgeAccentColorHex.get(), 0xFFD700);
        String title = firstJoin ? "&6&l初参加ようこそ！" : "&e&lようこそ！";
        String subtitle = "&f" + player.getName().getString() + " さん、マイクラ交流会へ！";
        sendTrigger(player, new VisualTriggerPayload(
                firstJoin ? VisualTriggerPayload.EVENT_FIRST_WELCOME : VisualTriggerPayload.EVENT_WELCOME,
                title,
                subtitle,
                cfg.visualBridgeWelcomeToastDurationTicks.get(),
                accent,
                cfg.welcomePlayJoinSound.get()
        ));
    }

    public static void triggerStopEvent(ServerPlayer player) {
        int accent = DiscordLinkConfig.parseHexColor(DiscordLinkConfig.INSTANCE.visualBridgeAccentColorHex.get(), 0xFFD700);
        sendTrigger(player, new VisualTriggerPayload(
                VisualTriggerPayload.EVENT_STOP,
                "",
                "",
                20,
                accent,
                false
        ));
    }

    public static void sendPrivateChestHover(ServerPlayer player, String ownerName, boolean isOwner) {
        int accent = isOwner ? 0xFFD700 : 0xFF5555;
        sendTrigger(player, new VisualTriggerPayload(
                "pchest_hover",
                ownerName == null ? "" : ownerName,
                isOwner ? "OWNER" : "LOCKED",
                14,
                accent,
                false
        ));
    }
}
