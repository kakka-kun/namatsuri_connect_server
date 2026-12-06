package com.namatsuri.discordlink.start;

import com.namatsuri.discordlink.config.StateStore;
import com.namatsuri.discordlink.home.HomeManager;
import com.namatsuri.discordlink.start.boss.BossEventManager;
import com.namatsuri.discordlink.start.hud.EventHudPresenter;
import com.namatsuri.discordlink.start.hud.VanillaServerHudPresenter;
import com.namatsuri.discordlink.start.ui.FirstJoinSpawnSelectMenu;
import com.namatsuri.discordlink.start.ui.MeetupChestMenu;
import com.namatsuri.discordlink.util.TextFormatUtil;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * /event コマンドのゲーム進行状態管理・再起動後復元・日数タイトル・開始エフェクト・補助UIを統括するマネージャー。
 */
public final class EventStartManager {
    private static final EventStartManager INSTANCE = new EventStartManager();

    private final EventHudPresenter hudPresenter = new VanillaServerHudPresenter();
    private final Map<UUID, Integer> pendingSpawnSelectTicks = new ConcurrentHashMap<>();
    private MinecraftServer server;
    private StateStore.EventStatus eventStatus = StateStore.EventStatus.RUNNING;
    private Instant startedAt;
    private int tickCounter = 0;

    public enum RtpTargetFilter {
        ALL("全員"),
        NEW_TODAY("新規ユーザー（本日初参加）"),
        EXISTING("既存ユーザー（前日以前から参加）"),
        UNSTARTED("未開始ユーザー（スタート未選択/未TP）"),
        DATE_FIRST_JOIN("指定日が初参加のユーザー"),
        DATE_JOINED("指定日に参加履歴があるユーザー"),
        EXPLICIT_TARGETS("指定ターゲット");

        private final String label;

        RtpTargetFilter(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    private EventStartManager() {
    }

    public static EventStartManager getInstance() {
        return INSTANCE;
    }

    public static String formatDayLabel(int dayCount) {
        return switch (dayCount) {
            case 2 -> "弐日目";
            case 3 -> "参日目";
            default -> "壱日目";
        };
    }

    public int getDayCount() {
        return StateStore.getInstance().getDayCount();
    }

    public String getCurrentDayLabel() {
        return formatDayLabel(getDayCount());
    }

    public void setDayCount(MinecraftServer server, int day, CommandSourceStack source) {
        StateStore.getInstance().setDayCount(day);
        String label = formatDayLabel(StateStore.getInstance().getDayCount());
        if (server != null) {
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                player.connection.send(new ClientboundSetTitlesAnimationPacket(10, 60, 20));
                player.connection.send(new ClientboundSetTitleTextPacket(TextFormatUtil.parse("&6&l" + label)));
                player.connection.send(new ClientboundSetSubtitleTextPacket(TextFormatUtil.parse("&eマイクラ交流会")));
                player.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.MASTER, 0.8f, 1.05f);
            }
        }
        if (source != null) {
            source.sendSuccess(
                    () -> TextFormatUtil.parse("&6[Event] &f開催日数を &e" + label + " &fに設定し、タイトルを表示しました。"),
                    true
            );
        }
    }

    public void onServerStarted(MinecraftServer server) {
        this.server = server;
        this.tickCounter = 0;
        StateStore store = StateStore.getInstance();
        this.eventStatus = store.getEventStatus();
        long savedMs = store.getEventStartedAtEpochMs();

        if (isGameInProgress()) {
            this.startedAt = savedMs > 0L ? Instant.ofEpochMilli(savedMs) : Instant.now();
            if (savedMs <= 0L) {
                store.setEventStatus(this.eventStatus, this.startedAt.toEpochMilli());
            }
            if (this.eventStatus == StateStore.EventStatus.RUNNING) {
                hudPresenter.startEventHud(server, this.startedAt);
            }
        } else {
            this.startedAt = null;
        }
    }

    public void onServerStopping(MinecraftServer server) {
        if (eventStatus == StateStore.EventStatus.RUNNING) {
            hudPresenter.stopEventHud(server);
        }
        this.server = null;
    }

    public void onServerTick(MinecraftServer server) {
        if (eventStatus != StateStore.EventStatus.RUNNING) {
            pendingSpawnSelectTicks.clear();
            return;
        }
        if (!pendingSpawnSelectTicks.isEmpty()) {
            Iterator<Map.Entry<UUID, Integer>> it = pendingSpawnSelectTicks.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<UUID, Integer> entry = it.next();
                int rem = entry.getValue() - 1;
                if (rem <= 0) {
                    it.remove();
                    ServerPlayer p = server.getPlayerList().getPlayer(entry.getKey());
                    if (p != null
                            && StateStore.getInstance().isPendingFirstJoinStart(p.getUUID())
                            && !PlayerJoinTracker.getInstance().isExcludedFromRandomTp(p)
                            && !BossEventManager.getInstance().isBossEventActive()) {
                        FirstJoinSpawnSelectMenu.open(p);
                    }
                } else {
                    entry.setValue(rem);
                }
            }
        }
        tickCounter++;
        if (tickCounter >= 20) {
            tickCounter = 0;
            hudPresenter.updateEventHud(server, startedAt);
        }
    }

    public void onPlayerJoin(ServerPlayer player, boolean isServerFirstJoin) {
        if (player == null) {
            return;
        }
        StateStore store = StateStore.getInstance();
        PlayerJoinTracker tracker = PlayerJoinTracker.getInstance();

        // 除外ユーザー、または既存メンバー（昨日以前に参加済み）は入室時に勝手なTP/選択画面を出さない
        if (tracker.isExcludedFromRandomTp(player) || (!isServerFirstJoin && tracker.isExistingBeforeToday(player.getUUID()))) {
            store.removePendingFirstJoinStart(player.getUUID());
            pendingSpawnSelectTicks.remove(player.getUUID());
            if (eventStatus == StateStore.EventStatus.RUNNING && server != null) {
                hudPresenter.updateEventHud(server, startedAt);
            } else {
                hudPresenter.onPlayerJoin(player, false);
            }
            return;
        }

        if (eventStatus == StateStore.EventStatus.RUNNING && server != null) {
            hudPresenter.updateEventHud(server, startedAt);
            if ((isServerFirstJoin || store.isPendingFirstJoinStart(player.getUUID()))
                    && !BossEventManager.getInstance().isBossEventActive()) {
                store.addPendingFirstJoinStart(player.getUUID());
                PlayerModeManager.getInstance().cancelPendingModeSelectMenu(player);
                pendingSpawnSelectTicks.put(player.getUUID(), 15);
            }
        } else if (eventStatus == StateStore.EventStatus.PAUSED) {
            hudPresenter.onPlayerJoin(player, false);
            if (isServerFirstJoin) {
                store.addPendingFirstJoinStart(player.getUUID());
            }
        } else {
            // 待機中(IDLE)などの進行中でない場合はランダムTPも選択予約も行わない
            hudPresenter.onPlayerJoin(player, false);
        }
    }

    public void refreshPlayerHud(ServerPlayer player) {
        if (server != null && eventStatus == StateStore.EventStatus.RUNNING) {
            hudPresenter.updateEventHud(server, startedAt);
        }
    }

    public void onPlayerLeave(ServerPlayer player) {
        if (player != null) {
            pendingSpawnSelectTicks.remove(player.getUUID());
        }
        hudPresenter.onPlayerLeave(player);
    }

    public void onConfigReloaded() {
        if (server != null) {
            hudPresenter.onConfigReloaded(server, eventStatus == StateStore.EventStatus.RUNNING, startedAt);
        }
    }

    public boolean executeStart(MinecraftServer server, Collection<ServerPlayer> candidates, CommandSourceStack source) {
        if (isGameInProgress()) {
            source.sendFailure(TextFormatUtil.parse(
                    "&c[Event] ゲームはすでに進行中です (" + getStatusDisplayName()
                            + "&c)。新しく /event start を実行する場合は先に &e/event stop &cを実行してください（任意タイミングのランダムTPは &e/event rtp &cが使用可能）。"
            ));
            return false;
        }

        PlayerJoinTracker tracker = PlayerJoinTracker.getInstance();
        List<ServerPlayer> tpTargets = new ArrayList<>();
        int skippedExistingOrExcluded = 0;
        for (ServerPlayer p : candidates) {
            if (p == null) {
                continue;
            }
            if (!tracker.isExcludedFromRandomTp(p) && tracker.isTodayFirstJoin(p.getUUID())) {
                tpTargets.add(p);
            } else {
                skippedExistingOrExcluded++;
            }
        }

        RandomTeleportService.TeleportResult result = new RandomTeleportService.TeleportResult(0, 0, 0, "");
        if (!tpTargets.isEmpty()) {
            result = RandomTeleportService.teleportPlayers(server, tpTargets);
            if (result.hasError()) {
                source.sendFailure(TextFormatUtil.parse("&c[Event] " + result.errorMessage()));
                return false;
            }
            applyStartPlayerEffects(tpTargets);
        }

        this.startedAt = Instant.now();
        this.eventStatus = StateStore.EventStatus.RUNNING;
        this.tickCounter = 0;
        StateStore store = StateStore.getInstance();
        store.clearGameParticipants();
        List<UUID> participantUuids = new ArrayList<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            participantUuids.add(p.getUUID());
        }
        for (ServerPlayer tpPlayer : tpTargets) {
            store.removePendingFirstJoinStart(tpPlayer.getUUID());
            pendingSpawnSelectTicks.remove(tpPlayer.getUUID());
        }
        store.markGameParticipants(participantUuids);
        store.setEventStatus(this.eventStatus, this.startedAt.toEpochMilli());

        // 開始タイトルはオンライン全員に表示
        hudPresenter.showStartTitle(server.getPlayerList().getPlayers());
        hudPresenter.startEventHud(server, startedAt);

        int tpOk = result.succeeded();
        int tpFail = result.failed();
        int skippedFinal = skippedExistingOrExcluded;
        source.sendSuccess(
                () -> TextFormatUtil.parse(String.format(
                        "&6[Event] &aマイクラ交流会（%s）を開始しました！ &7(本日初参加TP: %d人, 既存/除外維持: %d人%s)",
                        getCurrentDayLabel(),
                        tpOk,
                        skippedFinal,
                        tpFail > 0 ? ", TP失敗: " + tpFail + "人" : ""
                )),
                true
        );
        return true;
    }

    public boolean executeStart(MinecraftServer server, Collection<ServerPlayer> targets, ServerPlayer executor) {
        return executeStart(server, targets, executor.createCommandSourceStack());
    }

    /**
     * 任意のタイミングで条件に合致するオンラインプレイヤー（TP除外対象外）をランダムテレポートさせる (/event rtp)。
     */
    public boolean executeArbitraryRandomTp(
            MinecraftServer server,
            RtpTargetFilter filter,
            String targetDateOrNull,
            Collection<ServerPlayer> explicitTargets,
            CommandSourceStack source
    ) {
        if (server == null) {
            return false;
        }
        PlayerJoinTracker tracker = PlayerJoinTracker.getInstance();
        StateStore store = StateStore.getInstance();
        Collection<ServerPlayer> pool = filter == RtpTargetFilter.EXPLICIT_TARGETS && explicitTargets != null
                ? explicitTargets
                : server.getPlayerList().getPlayers();

        List<ServerPlayer> matched = new ArrayList<>();
        int excludedCount = 0;
        boolean ignoreExclusions = (filter == RtpTargetFilter.EXPLICIT_TARGETS);
        for (ServerPlayer p : pool) {
            if (p == null) {
                continue;
            }
            if (!ignoreExclusions && tracker.isExcludedFromRandomTp(p)) {
                excludedCount++;
                continue;
            }
            UUID uuid = p.getUUID();
            boolean match = switch (filter) {
                case ALL, EXPLICIT_TARGETS -> true;
                case NEW_TODAY -> tracker.isTodayFirstJoin(uuid);
                case EXISTING -> tracker.isExistingBeforeToday(uuid);
                case UNSTARTED -> !store.hasParticipatedInCurrentGame(uuid) || store.isPendingFirstJoinStart(uuid);
                case DATE_FIRST_JOIN -> tracker.isFirstJoinOnDate(uuid, targetDateOrNull);
                case DATE_JOINED -> tracker.hasJoinedOnDate(uuid, targetDateOrNull);
            };
            if (match) {
                matched.add(p);
            }
        }

        String label = (filter == RtpTargetFilter.DATE_FIRST_JOIN || filter == RtpTargetFilter.DATE_JOINED)
                ? filter.label() + " [" + targetDateOrNull + "]"
                : filter.label();

        if (matched.isEmpty()) {
            int exFinal = excludedCount;
            source.sendSuccess(
                    () -> TextFormatUtil.parse(String.format(
                            "&e[Event] 条件「%s」に該当するランダムTP対象者はオンラインに0人でした &7(除外対象スキップ: %d人)。",
                            label, exFinal
                    )),
                    false
            );
            return true;
        }

        RandomTeleportService.TeleportResult res = RandomTeleportService.teleportPlayers(server, matched, ignoreExclusions);
        if (res.hasError()) {
            source.sendFailure(TextFormatUtil.parse("&c[Event] " + res.errorMessage()));
            return false;
        }

        applyStartPlayerEffects(matched);
        List<UUID> uuids = new ArrayList<>();
        for (ServerPlayer p : matched) {
            uuids.add(p.getUUID());
            store.removePendingFirstJoinStart(p.getUUID());
            pendingSpawnSelectTicks.remove(p.getUUID());
        }
        store.markGameParticipants(uuids);

        int exFinal = excludedCount + res.excludedSkipped();
        source.sendSuccess(
                () -> TextFormatUtil.parse(String.format(
                        "&6[Event] &aランダムTPを実行しました [%s] &7(成功: %d人%s, 除外スキップ: %d人)",
                        label,
                        res.succeeded(),
                        res.failed() > 0 ? ", 失敗: " + res.failed() + "人" : "",
                        exFinal
                )),
                true
        );
        return true;
    }

    /**
     * ボスイベント途中参加者が観戦を離脱した際や、ボスイベント終了時に個別で /event start 相当を実行する。
     */
    public boolean executeSinglePlayerStart(MinecraftServer server, ServerPlayer player) {
        if (server == null || player == null) {
            return false;
        }
        if (PlayerJoinTracker.getInstance().isExcludedFromRandomTp(player)) {
            StateStore.getInstance().markGameParticipant(player.getUUID());
            return true;
        }
        List<ServerPlayer> single = List.of(player);
        RandomTeleportService.TeleportResult result = RandomTeleportService.teleportPlayers(server, single);
        if (result.hasError()) {
            player.sendSystemMessage(TextFormatUtil.parse("&c[Event] " + result.errorMessage()));
            return false;
        }
        applyStartPlayerEffects(single);
        hudPresenter.showStartTitle(single);
        StateStore.getInstance().removePendingFirstJoinStart(player.getUUID());
        StateStore.getInstance().markGameParticipant(player.getUUID());
        return true;
    }

    private static void applyStartPlayerEffects(Collection<ServerPlayer> targets) {
        for (ServerPlayer player : targets) {
            player.setHealth(player.getMaxHealth());
            player.getFoodData().setFoodLevel(20);
            player.getFoodData().setSaturation(20.0f);
            player.getFoodData().setExhaustion(0.0f);
            // スポーン後 5秒間 (100tick) の盲目
            player.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 100, 0, false, false));
        }
    }

    public boolean resumeEvent(MinecraftServer server, CommandSourceStack source) {
        if (eventStatus == StateStore.EventStatus.RUNNING) {
            source.sendFailure(TextFormatUtil.parse("&e[Event] ゲームはすでに進行中（HUD表示中）です。"));
            return false;
        }
        if (this.startedAt == null) {
            this.startedAt = Instant.now();
        }
        this.eventStatus = StateStore.EventStatus.RUNNING;
        this.tickCounter = 0;
        StateStore store = StateStore.getInstance();
        store.setEventStatus(this.eventStatus, this.startedAt.toEpochMilli());
        hudPresenter.startEventHud(server, this.startedAt);

        List<ServerPlayer> pendingFirstJoinPlayers = new ArrayList<>();
        for (String uuidStr : store.getPendingFirstJoinStartUuids()) {
            try {
                ServerPlayer p = server.getPlayerList().getPlayer(UUID.fromString(uuidStr));
                if (p != null) {
                    if (PlayerJoinTracker.getInstance().isExcludedFromRandomTp(p)) {
                        store.removePendingFirstJoinStart(p.getUUID());
                    } else {
                        pendingFirstJoinPlayers.add(p);
                    }
                }
            } catch (IllegalArgumentException ignored) {
            }
        }

        if (!pendingFirstJoinPlayers.isEmpty()) {
            for (ServerPlayer p : pendingFirstJoinPlayers) {
                PlayerModeManager.getInstance().cancelPendingModeSelectMenu(p);
                FirstJoinSpawnSelectMenu.open(p);
            }
            source.sendSuccess(
                    () -> TextFormatUtil.parse(String.format(
                            "&6[Event] &aゲームを再開しました（サーバー初参加者 &e%d人 &aにスタート地点選択画面を表示）。",
                            pendingFirstJoinPlayers.size()
                    )),
                    true
            );
        } else {
            source.sendSuccess(
                    () -> TextFormatUtil.parse("&6[Event] &aゲームを再開しました（HUDを全体表示・TPは未実行）。"),
                    true
            );
        }
        return true;
    }

    public boolean executeFirstJoinRandomStart(MinecraftServer server, ServerPlayer player) {
        if (server == null || player == null) {
            return false;
        }
        if (PlayerJoinTracker.getInstance().isExcludedFromRandomTp(player)) {
            StateStore.getInstance().removePendingFirstJoinStart(player.getUUID());
            player.sendSystemMessage(TextFormatUtil.parse("&e[Event] あなたはランダムTP除外対象のため移動をスキップしました。"));
            return true;
        }
        List<ServerPlayer> single = List.of(player);
        RandomTeleportService.TeleportResult result = RandomTeleportService.teleportPlayers(server, single);
        if (result.hasError()) {
            player.sendSystemMessage(TextFormatUtil.parse("&c[Event] " + result.errorMessage()));
            return false;
        }
        applyStartPlayerEffects(single);
        hudPresenter.showStartTitle(single);
        StateStore store = StateStore.getInstance();
        store.removePendingFirstJoinStart(player.getUUID());
        store.markGameParticipant(player.getUUID());
        PlayerModeManager.getInstance().delayModeSelectMenu(player, 120);
        return true;
    }

    public boolean executeFirstJoinMainHomeStart(MinecraftServer server, ServerPlayer player) {
        if (server == null || player == null) {
            return false;
        }
        if (!HomeManager.getInstance().teleportToMainHomeForStart(player)) {
            return false;
        }
        List<ServerPlayer> single = List.of(player);
        applyStartPlayerEffects(single);
        hudPresenter.showStartTitle(single);
        StateStore store = StateStore.getInstance();
        store.removePendingFirstJoinStart(player.getUUID());
        store.markGameParticipant(player.getUUID());
        PlayerModeManager.getInstance().delayModeSelectMenu(player, 120);
        return true;
    }

    public boolean openFirstJoinSpawnSelectIfPending(ServerPlayer player) {
        if (player == null) {
            return false;
        }
        if (eventStatus != StateStore.EventStatus.RUNNING || BossEventManager.getInstance().isBossEventActive()) {
            player.sendSystemMessage(TextFormatUtil.parse("&c[Event] 現在スタート地点選択は利用できません。"));
            return false;
        }
        if (!StateStore.getInstance().isPendingFirstJoinStart(player.getUUID())) {
            player.sendSystemMessage(TextFormatUtil.parse("&c[Event] あなたはすでにスタート地点を選択済みです。"));
            return false;
        }
        FirstJoinSpawnSelectMenu.open(player);
        return true;
    }

    public boolean pauseEvent(MinecraftServer server, CommandSourceStack source) {
        if (!isGameInProgress()) {
            source.sendFailure(TextFormatUtil.parse("&c[Event] 現在ゲームは進行中ではありません。"));
            return false;
        }
        if (eventStatus == StateStore.EventStatus.PAUSED) {
            source.sendFailure(TextFormatUtil.parse("&e[Event] ゲームはすでに一時停止中（HUD全体非表示）です。"));
            return false;
        }
        this.eventStatus = StateStore.EventStatus.PAUSED;
        long ms = this.startedAt != null ? this.startedAt.toEpochMilli() : System.currentTimeMillis();
        StateStore.getInstance().setEventStatus(this.eventStatus, ms);
        hudPresenter.stopEventHud(server);
        source.sendSuccess(
                () -> TextFormatUtil.parse("&6[Event] &eゲームを一時停止しました（進行中を維持・HUDを全体非表示）。&7/event resume で再開できます。"),
                true
        );
        return true;
    }

    public boolean toggleGlobalHud(MinecraftServer server, CommandSourceStack source) {
        if (eventStatus == StateStore.EventStatus.RUNNING) {
            return pauseEvent(server, source);
        }
        return resumeEvent(server, source);
    }

    public boolean setGlobalHudVisible(MinecraftServer server, boolean visible, CommandSourceStack source) {
        return visible ? resumeEvent(server, source) : pauseEvent(server, source);
    }

    public void setStatusDirect(StateStore.EventStatus status, MinecraftServer server, long startedMs) {
        this.eventStatus = status == null ? StateStore.EventStatus.IDLE : status;
        this.startedAt = startedMs > 0L ? Instant.ofEpochMilli(startedMs) : (isGameInProgress() ? Instant.now() : null);
        StateStore.getInstance().setEventStatus(this.eventStatus, this.startedAt != null ? this.startedAt.toEpochMilli() : 0L);
        if (this.eventStatus == StateStore.EventStatus.RUNNING && server != null) {
            hudPresenter.startEventHud(server, this.startedAt);
        } else if (this.eventStatus != StateStore.EventStatus.RUNNING && server != null) {
            hudPresenter.stopEventHud(server);
        }
    }

    public void stopEvent(MinecraftServer server) {
        this.eventStatus = StateStore.EventStatus.IDLE;
        this.startedAt = null;
        pendingSpawnSelectTicks.clear();
        StateStore.getInstance().clearPendingFirstJoinStartUuids();
        StateStore.getInstance().clearGameParticipants();
        StateStore.getInstance().setEventStatus(StateStore.EventStatus.IDLE, 0L);
        hudPresenter.stopEventHud(server);
    }

    public void openMenu(ServerPlayer player) {
        MeetupChestMenu.open(player);
    }

    public StateStore.EventStatus getEventStatus() {
        return eventStatus;
    }

    public boolean isGameInProgress() {
        return eventStatus == StateStore.EventStatus.RUNNING
                || eventStatus == StateStore.EventStatus.PAUSED
                || eventStatus == StateStore.EventStatus.BOSS_PREPARING
                || eventStatus == StateStore.EventStatus.BOSS_BATTLE;
    }

    public boolean isEventActive() {
        return eventStatus == StateStore.EventStatus.RUNNING;
    }

    public String getStatusDisplayName() {
        return switch (eventStatus) {
            case RUNNING -> "&a進行中 (HUD表示)";
            case PAUSED -> "&e一時停止中 (HUD全体非表示)";
            case BOSS_PREPARING -> StateStore.getInstance().getActiveBossPreset().preparingStatusName;
            case BOSS_BATTLE -> StateStore.getInstance().getActiveBossPreset().battleStatusName;
            case IDLE -> "&7待機中 (未開始)";
        };
    }

    public long getElapsedSeconds() {
        if (!isGameInProgress() || startedAt == null) {
            return 0L;
        }
        return Math.max(0L, Duration.between(startedAt, Instant.now()).getSeconds());
    }
}
