package com.namatsuri.discordlink.welcome;

import com.namatsuri.discordlink.config.DiscordLinkConfig;
import com.namatsuri.discordlink.network.ServerVisualBridge;
import com.namatsuri.discordlink.start.PlayerJoinTracker;
import com.namatsuri.discordlink.util.TextFormatUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

import java.util.List;

/**
 * 入室・退室時の Welcome / Goodbye メッセージと初参加判定・個別案内を管理するサービス。
 */
public final class WelcomeMessageService {
    private WelcomeMessageService() {
    }

    public static boolean isVanillaJoinMessage(Component message) {
        if (message != null && message.getContents() instanceof TranslatableContents tc) {
            String key = tc.getKey();
            return "multiplayer.player.joined".equals(key) || "multiplayer.player.joined.renamed".equals(key);
        }
        return false;
    }

    public static boolean isVanillaLeaveMessage(Component message) {
        if (message != null && message.getContents() instanceof TranslatableContents tc) {
            return "multiplayer.player.left".equals(tc.getKey());
        }
        return false;
    }

    public static boolean onPlayerJoin(ServerPlayer player) {
        if (player == null || !DiscordLinkConfig.SPEC.isLoaded()) {
            return false;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return false;
        }

        DiscordLinkConfig cfg = DiscordLinkConfig.INSTANCE;
        boolean firstJoin = PlayerJoinTracker.getInstance().consumeIsFirstJoin(player);
        String playerName = player.getName().getString();
        String online = String.valueOf(server.getPlayerCount());
        String max = String.valueOf(server.getMaxPlayers());

        if (cfg.welcomeEnabled.get()) {
            String template = firstJoin && !cfg.welcomeFirstJoinBroadcastFormat.get().isBlank()
                    ? cfg.welcomeFirstJoinBroadcastFormat.get()
                    : cfg.welcomeJoinBroadcastFormat.get();
            if (template != null && !template.isBlank()) {
                String formatted = applyPlaceholders(template, playerName, online, max);
                server.getPlayerList().broadcastSystemMessage(TextFormatUtil.parse(formatted), false);
            }

            if (cfg.welcomePersonalEnabled.get()) {
                List<? extends String> lines = firstJoin
                        ? cfg.welcomePersonalFirstJoinLines.get()
                        : cfg.welcomePersonalLines.get();
                for (String line : lines) {
                    if (line == null) {
                        continue;
                    }
                    String formatted = applyPlaceholders(line, playerName, online, max);
                    player.sendSystemMessage(TextFormatUtil.parse(formatted));
                }
            }

            if (cfg.welcomePlayJoinSound.get()) {
                player.playNotifySound(
                        firstJoin ? SoundEvents.PLAYER_LEVELUP : SoundEvents.EXPERIENCE_ORB_PICKUP,
                        SoundSource.MASTER,
                        0.8f,
                        firstJoin ? 1.0f : 1.15f
                );
            }
        }

        ServerVisualBridge.triggerWelcome(player, firstJoin);
        return firstJoin;
    }

    public static void onPlayerLeave(ServerPlayer player) {
        if (player == null || !DiscordLinkConfig.SPEC.isLoaded()) {
            return;
        }
        MinecraftServer server = player.getServer();
        DiscordLinkConfig cfg = DiscordLinkConfig.INSTANCE;
        if (server == null || !cfg.welcomeEnabled.get()) {
            return;
        }

        String template = cfg.welcomeLeaveBroadcastFormat.get();
        if (template == null || template.isBlank()) {
            return;
        }

        int remaining = 0;
        for (ServerPlayer onlinePlayer : server.getPlayerList().getPlayers()) {
            if (!onlinePlayer.getUUID().equals(player.getUUID())) {
                remaining++;
            }
        }

        String formatted = applyPlaceholders(
                template,
                player.getName().getString(),
                String.valueOf(remaining),
                String.valueOf(server.getMaxPlayers())
        );
        Component msg = TextFormatUtil.parse(formatted);
        server.sendSystemMessage(msg);
        for (ServerPlayer onlinePlayer : server.getPlayerList().getPlayers()) {
            if (!onlinePlayer.getUUID().equals(player.getUUID())) {
                onlinePlayer.sendSystemMessage(msg);
            }
        }
    }

    private static String applyPlaceholders(String template, String playerName, String online, String max) {
        return template
                .replace("{player}", playerName)
                .replace("{online}", online)
                .replace("{max}", max);
    }
}
