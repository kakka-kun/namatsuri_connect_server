package com.namatsuri.discordlink.start.hud;

import com.namatsuri.discordlink.config.DiscordLinkConfig;
import com.namatsuri.discordlink.network.ServerVisualBridge;
import com.namatsuri.discordlink.network.VisualHudStatePayload;
import com.namatsuri.discordlink.start.EventStartManager;
import com.namatsuri.discordlink.start.PlayerModeManager;
import com.namatsuri.discordlink.util.TextFormatUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.numbers.BlankFormat;
import net.minecraft.network.protocol.game.ClientboundSetDisplayObjectivePacket;
import net.minecraft.network.protocol.game.ClientboundSetObjectivePacket;
import net.minecraft.network.protocol.game.ClientboundSetScorePacket;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.scores.criteria.ObjectiveCriteria;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * バニラクライアント向けのタイトル・ボスバー・右側サイドバーHUDと、
 * クライアント側ビジュアルMOD向けの VisualHudStatePayload 同期を統合管理するプレゼンター。
 */
public final class VanillaServerHudPresenter implements EventHudPresenter {
    private static final String SIDEBAR_OBJECTIVE_NAME = "namatsuri_hud";
    private static final String[] ENTRY_KEYS = {
            "§0§r", "§1§r", "§2§r", "§3§r", "§4§r", "§5§r", "§6§r", "§7§r",
            "§8§r", "§9§r", "§a§r", "§b§r", "§c§r", "§d§r", "§e§r"
    };

    private boolean hudActive = false;
    private ServerBossEvent bossBar;
    private final Set<UUID> sidebarReceivers = new HashSet<>();

    @Override
    public void showStartTitle(Collection<ServerPlayer> targets) {
        DiscordLinkConfig cfg = DiscordLinkConfig.INSTANCE;
        String dayLabel = EventStartManager.getInstance().getCurrentDayLabel();
        Component vanillaTitle = TextFormatUtil.parse("&6&l" + dayLabel);
        Component vanillaSubtitle = TextFormatUtil.parse("&eようこそ　マイクラ交流会へ！");
        int fadeIn = cfg.startTitleFadeInTicks.get();
        int stay = cfg.startTitleStayTicks.get();
        int fadeOut = cfg.startTitleFadeOutTicks.get();
        boolean playSound = cfg.startPlaySound.get();

        for (ServerPlayer player : targets) {
            ServerVisualBridge.triggerStartEvent(player);

            if (!ServerVisualBridge.shouldHideVanillaHudFor(player)) {
                player.connection.send(new ClientboundSetTitlesAnimationPacket(fadeIn, stay, fadeOut));
                player.connection.send(new ClientboundSetTitleTextPacket(vanillaTitle));
                if (!cfg.startVanillaSubtitle.get().isBlank()) {
                    player.connection.send(new ClientboundSetSubtitleTextPacket(vanillaSubtitle));
                }
                if (playSound) {
                    player.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.MASTER, 0.9f, 1.0f);
                }
            }
        }
    }

    @Override
    public void startEventHud(MinecraftServer server, Instant startedAt) {
        this.hudActive = true;
        updateEventHud(server, startedAt);
    }

    @Override
    public void updateEventHud(MinecraftServer server, Instant startedAt) {
        if (!hudActive || server == null) {
            return;
        }
        DiscordLinkConfig cfg = DiscordLinkConfig.INSTANCE;
        long elapsedSeconds = startedAt == null ? 0L : Math.max(0L, Duration.between(startedAt, Instant.now()).getSeconds());
        String elapsed = TextFormatUtil.formatElapsed(elapsedSeconds);
        String online = String.valueOf(server.getPlayerCount());
        String max = String.valueOf(server.getMaxPlayers());

        // 1. ボスバー更新 (バニラ側)
        if (cfg.startHudBossBarEnabled.get()) {
            ensureBossBar(cfg);
            String barText = applyPlaceholders(cfg.startHudBossBarText.get(), online, max, elapsed);
            bossBar.setName(TextFormatUtil.parse(barText));
            bossBar.setColor(parseBossColor(cfg.startHudBossBarColor.get()));
            bossBar.setOverlay(parseBossOverlay(cfg.startHudBossBarOverlay.get()));
            bossBar.setProgress(1.0f);

            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                boolean recording = PlayerModeManager.getInstance().isRecordingMode(player);
                if (recording || ServerVisualBridge.shouldHideVanillaHudFor(player)) {
                    bossBar.removePlayer(player);
                } else if (!bossBar.getPlayers().contains(player)) {
                    bossBar.addPlayer(player);
                }
            }
        } else {
            clearBossBar();
        }

        // 2. サイドバー更新 (プレイヤー単位パケットでワールドスコアボードを汚さず、MOD導入者には重複非表示)
        if (cfg.startHudSidebarEnabled.get()) {
            sendSidebarToVanillaPlayers(server, cfg, online, max, elapsed);
        } else {
            clearAllSidebars(server);
        }

        // 3. クライアント側ビジュアルMODへ HUD 状態同期
        List<String> visualLines = new ArrayList<>();
        for (String line : cfg.startHudSidebarLines.get()) {
            if (line != null) {
                visualLines.add(applyPlaceholders(line, online, max, elapsed));
            }
        }
        int accent = DiscordLinkConfig.parseHexColor(cfg.visualBridgeAccentColorHex.get(), 0xFFD700);
        VisualHudStatePayload payload = new VisualHudStatePayload(
                true,
                cfg.startHudSidebarTitle.get(),
                "開催中",
                server.getPlayerCount(),
                server.getMaxPlayers(),
                elapsedSeconds,
                visualLines,
                accent
        );
        VisualHudStatePayload inactivePayload = new VisualHudStatePayload(false, "", "", 0, 0, 0L, List.of(), accent);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            boolean recording = PlayerModeManager.getInstance().isRecordingMode(player);
            ServerVisualBridge.sendHudState(player, recording ? inactivePayload : payload);
        }
    }

    @Override
    public void stopEventHud(MinecraftServer server) {
        this.hudActive = false;
        clearBossBar();
        if (server != null) {
            clearAllSidebars(server);
            int accent = DiscordLinkConfig.parseHexColor(DiscordLinkConfig.INSTANCE.visualBridgeAccentColorHex.get(), 0xFFD700);
            VisualHudStatePayload inactive = new VisualHudStatePayload(false, "", "", 0, 0, 0L, List.of(), accent);
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                ServerVisualBridge.sendHudState(player, inactive);
                ServerVisualBridge.triggerStopEvent(player);
            }
        }
        sidebarReceivers.clear();
    }

    @Override
    public void onPlayerJoin(ServerPlayer player, boolean eventActive) {
        if (!eventActive || !hudActive || player == null) {
            return;
        }
        MinecraftServer server = player.getServer();
        if (server != null) {
            updateEventHud(server, null);
        }
    }

    @Override
    public void onPlayerLeave(ServerPlayer player) {
        if (player == null) {
            return;
        }
        if (bossBar != null) {
            bossBar.removePlayer(player);
        }
        sidebarReceivers.remove(player.getUUID());
    }

    @Override
    public void onConfigReloaded(MinecraftServer server, boolean eventActive, Instant startedAt) {
        if (eventActive && hudActive) {
            updateEventHud(server, startedAt);
        }
    }

    @Override
    public boolean isHudActive() {
        return hudActive;
    }

    private void ensureBossBar(DiscordLinkConfig cfg) {
        if (bossBar == null) {
            bossBar = new ServerBossEvent(
                    Component.empty(),
                    parseBossColor(cfg.startHudBossBarColor.get()),
                    parseBossOverlay(cfg.startHudBossBarOverlay.get())
            );
            bossBar.setVisible(true);
        }
    }

    private void clearBossBar() {
        if (bossBar != null) {
            bossBar.removeAllPlayers();
            bossBar.setVisible(false);
            bossBar = null;
        }
    }

    private void sendSidebarToVanillaPlayers(
            MinecraftServer server,
            DiscordLinkConfig cfg,
            String online,
            String max,
            String elapsed
    ) {
        Scoreboard dummyBoard = new Scoreboard();
        Component title = TextFormatUtil.parse(applyPlaceholders(cfg.startHudSidebarTitle.get(), online, max, elapsed));
        Objective objective = dummyBoard.addObjective(
                SIDEBAR_OBJECTIVE_NAME,
                ObjectiveCriteria.DUMMY,
                title,
                ObjectiveCriteria.RenderType.INTEGER,
                false,
                BlankFormat.INSTANCE
        );

        List<? extends String> rawLines = cfg.startHudSidebarLines.get();
        int count = Math.min(ENTRY_KEYS.length, rawLines.size());

        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            boolean recording = PlayerModeManager.getInstance().isRecordingMode(player);
            if (recording || ServerVisualBridge.shouldHideVanillaHudFor(player)) {
                if (sidebarReceivers.remove(player.getUUID())) {
                    removeSidebarForPlayer(player, objective);
                }
                continue;
            }

            boolean firstTime = sidebarReceivers.add(player.getUUID());
            if (firstTime) {
                player.connection.send(new ClientboundSetObjectivePacket(objective, ClientboundSetObjectivePacket.METHOD_ADD));
                player.connection.send(new ClientboundSetDisplayObjectivePacket(DisplaySlot.SIDEBAR, objective));
            } else {
                player.connection.send(new ClientboundSetObjectivePacket(objective, ClientboundSetObjectivePacket.METHOD_CHANGE));
            }

            for (int i = 0; i < count; i++) {
                String lineText = applyPlaceholders(rawLines.get(i), online, max, elapsed);
                Component lineComp = TextFormatUtil.parse(lineText);
                int score = count - i;
                player.connection.send(new ClientboundSetScorePacket(
                        ENTRY_KEYS[i],
                        SIDEBAR_OBJECTIVE_NAME,
                        score,
                        Optional.of(lineComp),
                        Optional.of(BlankFormat.INSTANCE)
                ));
            }
        }
    }

    private void clearAllSidebars(MinecraftServer server) {
        if (sidebarReceivers.isEmpty()) {
            return;
        }
        Scoreboard dummyBoard = new Scoreboard();
        Objective objective = dummyBoard.addObjective(
                SIDEBAR_OBJECTIVE_NAME,
                ObjectiveCriteria.DUMMY,
                Component.empty(),
                ObjectiveCriteria.RenderType.INTEGER,
                false,
                BlankFormat.INSTANCE
        );
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (sidebarReceivers.remove(player.getUUID())) {
                removeSidebarForPlayer(player, objective);
            }
        }
        sidebarReceivers.clear();
    }

    private static void removeSidebarForPlayer(ServerPlayer player, Objective objective) {
        player.connection.send(new ClientboundSetDisplayObjectivePacket(DisplaySlot.SIDEBAR, null));
        player.connection.send(new ClientboundSetObjectivePacket(objective, ClientboundSetObjectivePacket.METHOD_REMOVE));
    }

    private static String applyPlaceholders(String text, String online, String max, String elapsed) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        return text
                .replace("{online}", online)
                .replace("{max}", max)
                .replace("{elapsed}", elapsed);
    }

    private static BossEvent.BossBarColor parseBossColor(String raw) {
        if (raw == null) {
            return BossEvent.BossBarColor.YELLOW;
        }
        try {
            return BossEvent.BossBarColor.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return BossEvent.BossBarColor.YELLOW;
        }
    }

    private static BossEvent.BossBarOverlay parseBossOverlay(String raw) {
        if (raw == null) {
            return BossEvent.BossBarOverlay.PROGRESS;
        }
        try {
            return BossEvent.BossBarOverlay.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return BossEvent.BossBarOverlay.PROGRESS;
        }
    }
}
