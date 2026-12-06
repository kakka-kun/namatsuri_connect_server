package com.namatsuri.discordlink.start;

import com.namatsuri.discordlink.analytics.AnalyticsCollector;
import com.namatsuri.discordlink.config.DiscordLinkConfig;
import com.namatsuri.discordlink.config.StateStore;
import com.namatsuri.discordlink.start.boss.BossEventManager;
import com.namatsuri.discordlink.start.ui.RecordingModeSelectMenu;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * プレイヤーごとの「撮影モード (RECORDING)」と「参加者モード (PARTICIPANT)」を管理するマネージャー。
 */
public final class PlayerModeManager {
    public enum PlayerMode {
        PARTICIPANT,
        RECORDING
    }

    private static final PlayerModeManager INSTANCE = new PlayerModeManager();

    private final Map<UUID, PlayerMode> modes = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> pendingMenuDelayTicks = new ConcurrentHashMap<>();

    private PlayerModeManager() {
    }

    public static PlayerModeManager getInstance() {
        return INSTANCE;
    }

    public void onPlayerJoin(ServerPlayer player) {
        if (player == null) {
            return;
        }
        if (BossEventManager.getInstance().isBossEventActive()
                && !StateStore.getInstance().isSavedBossParticipant(player.getUUID())) {
            return;
        }
        if (DiscordLinkConfig.SPEC.isLoaded() && DiscordLinkConfig.INSTANCE.startOpenModeSelectOnJoin.get()) {
            pendingMenuDelayTicks.put(player.getUUID(), 20);
        }
    }

    public void delayModeSelectMenu(ServerPlayer player, int delayTicks) {
        if (player == null) {
            return;
        }
        if (DiscordLinkConfig.SPEC.isLoaded() && DiscordLinkConfig.INSTANCE.startOpenModeSelectOnJoin.get()) {
            pendingMenuDelayTicks.put(player.getUUID(), Math.max(1, delayTicks));
        }
    }

    public void cancelPendingModeSelectMenu(ServerPlayer player) {
        if (player != null) {
            pendingMenuDelayTicks.remove(player.getUUID());
        }
    }

    public void onPlayerLeave(ServerPlayer player) {
        if (player == null) {
            return;
        }
        pendingMenuDelayTicks.remove(player.getUUID());
        modes.remove(player.getUUID());
    }

    public void onServerTick(MinecraftServer server) {
        if (server == null || pendingMenuDelayTicks.isEmpty()) {
            return;
        }
        Iterator<Map.Entry<UUID, Integer>> it = pendingMenuDelayTicks.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Integer> entry = it.next();
            int remaining = entry.getValue() - 1;
            if (remaining <= 0) {
                it.remove();
                ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
                if (player != null) {
                    RecordingModeSelectMenu.open(player);
                }
            } else {
                entry.setValue(remaining);
            }
        }
    }

    public void setMode(ServerPlayer player, PlayerMode mode) {
        if (player == null || mode == null) {
            return;
        }
        modes.put(player.getUUID(), mode);
        EventStartManager.getInstance().refreshPlayerHud(player);
        BossEventManager.getInstance().syncBossBarForAll(player.getServer());
        AnalyticsCollector.getInstance().onPlayerModeChanged(player);
    }

    public PlayerMode getMode(UUID uuid) {
        return uuid == null ? PlayerMode.PARTICIPANT : modes.getOrDefault(uuid, PlayerMode.PARTICIPANT);
    }

    public boolean isRecordingMode(ServerPlayer player) {
        return player != null && getMode(player.getUUID()) == PlayerMode.RECORDING;
    }
}
