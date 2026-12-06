package com.namatsuri.discordlink.analytics;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.namatsuri.discordlink.config.DiscordLinkConfig;
import com.namatsuri.discordlink.network.ServerVisualBridge;
import com.namatsuri.discordlink.start.EventStartManager;
import com.namatsuri.discordlink.start.PlayerModeManager;
import com.namatsuri.discordlink.tab.ServerPerformanceTracker;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.ServerStatsCounter;
import net.minecraft.stats.Stats;

import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;

/**
 * サーバーの負荷を最小限に抑えながら、参加者・平均TPS・プレイヤー統計（キル数等）を
 * リングバッファと事前JSON化キャッシュで保持する軽量アナリティクスコレクター。
 */
public final class AnalyticsCollector {
    private static final AnalyticsCollector INSTANCE = new AnalyticsCollector();
    private static final Gson GSON = new GsonBuilder().create();
    private static final int MAX_TRACKED_PLAYERS = 500;

    private final Deque<TimeSeriesPoint> history = new ArrayDeque<>();
    private final Map<UUID, PlayerMetrics> trackedPlayers = new LinkedHashMap<>();
    private final AtomicReference<byte[]> cachedJsonBytes = new AtomicReference<>(
            "{\"ready\":false}".getBytes(StandardCharsets.UTF_8)
    );

    private ExecutorService serializerExecutor;
    private MinecraftServer server;
    private int tickCounter = 0;
    private long serverStartedEpochMs = System.currentTimeMillis();
    private double sessionTpsSum = 0.0;
    private long sessionTpsSamples = 0L;
    private int peakOnlinePlayers = 0;

    private AnalyticsCollector() {
    }

    public static AnalyticsCollector getInstance() {
        return INSTANCE;
    }

    public synchronized void onServerStarted(MinecraftServer server) {
        this.server = server;
        this.tickCounter = 0;
        this.serverStartedEpochMs = System.currentTimeMillis();
        this.sessionTpsSum = 0.0;
        this.sessionTpsSamples = 0L;
        this.peakOnlinePlayers = 0;
        this.history.clear();
        this.trackedPlayers.clear();

        ensureSerializer();
        captureSample(server);
    }

    public synchronized void onServerStopping() {
        if (serializerExecutor != null) {
            serializerExecutor.shutdownNow();
            serializerExecutor = null;
        }
        this.server = null;
    }

    public void onServerTick(MinecraftServer server) {
        if (server == null || !DiscordLinkConfig.SPEC.isLoaded() || !DiscordLinkConfig.INSTANCE.analyticsEnabled.get()) {
            return;
        }
        int intervalTicks = Math.max(1, DiscordLinkConfig.INSTANCE.analyticsSampleIntervalSeconds.get()) * 20;
        tickCounter++;
        if (tickCounter >= intervalTicks) {
            tickCounter = 0;
            captureSample(server);
        }
    }

    public void onPlayerJoin(ServerPlayer player) {
        if (player == null || server == null || !DiscordLinkConfig.SPEC.isLoaded() || !DiscordLinkConfig.INSTANCE.analyticsEnabled.get()) {
            return;
        }
        updatePlayerEntry(player, true);
        dispatchSnapshotAsync(server);
    }

    public void onPlayerLeave(ServerPlayer player) {
        if (player == null || server == null || !DiscordLinkConfig.SPEC.isLoaded() || !DiscordLinkConfig.INSTANCE.analyticsEnabled.get()) {
            return;
        }
        updatePlayerEntry(player, false);
        dispatchSnapshotAsync(server);
    }

    public void onPlayerModeChanged(ServerPlayer player) {
        if (player == null || server == null || !DiscordLinkConfig.SPEC.isLoaded() || !DiscordLinkConfig.INSTANCE.analyticsEnabled.get()) {
            return;
        }
        updatePlayerEntry(player, true);
        dispatchSnapshotAsync(server);
    }

    public byte[] getCachedJsonBytes() {
        return cachedJsonBytes.get();
    }

    public synchronized double getSessionAverageTps() {
        return sessionTpsSamples == 0 ? 20.0 : round2(sessionTpsSum / sessionTpsSamples);
    }

    public synchronized int getTrackedPlayerCount() {
        return trackedPlayers.size();
    }

    private synchronized void captureSample(MinecraftServer srv) {
        if (srv == null) {
            return;
        }
        DiscordLinkConfig cfg = DiscordLinkConfig.INSTANCE;
        long nowMs = System.currentTimeMillis();
        double tps = round2(ServerPerformanceTracker.getTps(srv));
        double mspt = round2(ServerPerformanceTracker.getMspt(srv));
        int online = srv.getPlayerCount();
        Runtime rt = Runtime.getRuntime();
        long heapUsedMb = (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L);
        long heapMaxMb = rt.maxMemory() / (1024L * 1024L);

        sessionTpsSum += tps;
        sessionTpsSamples++;
        if (online > peakOnlinePlayers) {
            peakOnlinePlayers = online;
        }

        int maxHistory = Math.max(30, cfg.analyticsHistorySize.get());
        long pingSum = 0L;
        int pingCount = 0;
        int maxPing = 0;
        for (ServerPlayer player : srv.getPlayerList().getPlayers()) {
            updatePlayerEntryInternal(player, true, nowMs);
            if (player.connection != null) {
                int p = Math.max(0, player.connection.latency());
                pingSum += p;
                pingCount++;
                if (p > maxPing) {
                    maxPing = p;
                }
            }
        }
        double avgPingMs = pingCount > 0 ? round2(pingSum / (double) pingCount) : 0.0;

        history.addLast(new TimeSeriesPoint(nowMs, tps, mspt, online, avgPingMs, maxPing, heapUsedMb, heapMaxMb));
        while (history.size() > maxHistory) {
            history.removeFirst();
        }

        dispatchSnapshotAsync(srv);
    }

    private synchronized void updatePlayerEntry(ServerPlayer player, boolean online) {
        updatePlayerEntryInternal(player, online, System.currentTimeMillis());
    }

    private void updatePlayerEntryInternal(ServerPlayer player, boolean online, long nowMs) {
        if (trackedPlayers.size() >= MAX_TRACKED_PLAYERS && !trackedPlayers.containsKey(player.getUUID())) {
            UUID oldestOffline = null;
            for (Map.Entry<UUID, PlayerMetrics> e : trackedPlayers.entrySet()) {
                if (!e.getValue().online()) {
                    oldestOffline = e.getKey();
                    break;
                }
            }
            if (oldestOffline != null) {
                trackedPlayers.remove(oldestOffline);
            }
        }

        ServerStatsCounter stats = player.getStats();
        int mobKills = stats.getValue(Stats.CUSTOM, Stats.MOB_KILLS);
        int playerKills = stats.getValue(Stats.CUSTOM, Stats.PLAYER_KILLS);
        int totalKills = mobKills + playerKills;
        int deaths = stats.getValue(Stats.CUSTOM, Stats.DEATHS);
        double kdRatio = deaths == 0 ? totalKills : round2(totalKills / (double) deaths);
        long playTimeSeconds = stats.getValue(Stats.CUSTOM, Stats.PLAY_TIME) / 20L;
        long distanceMeters = ((long) stats.getValue(Stats.CUSTOM, Stats.WALK_ONE_CM)
                + stats.getValue(Stats.CUSTOM, Stats.SPRINT_ONE_CM)
                + stats.getValue(Stats.CUSTOM, Stats.FLY_ONE_CM)) / 100L;
        int damageDealt = stats.getValue(Stats.CUSTOM, Stats.DAMAGE_DEALT) / 10;
        int jumps = stats.getValue(Stats.CUSTOM, Stats.JUMP);

        String uuidStr = player.getUUID().toString();
        String name = player.getName().getString();
        String template = DiscordLinkConfig.SPEC.isLoaded() ? DiscordLinkConfig.INSTANCE.skinHeadUrlTemplate.get() : "https://mc-heads.net/avatar/{uuid}/64";
        String skinHeadUrl = (template == null || template.isBlank() ? "https://mc-heads.net/avatar/{uuid}/64" : template)
                .replace("{uuid}", uuidStr)
                .replace("{uuid_nodash}", uuidStr.replace("-", ""))
                .replace("{player}", name);

        PlayerMetrics prev = trackedPlayers.get(player.getUUID());
        boolean hasVisualMod = online ? ServerVisualBridge.hasVisualClient(player) : (prev != null && prev.hasVisualMod());

        PlayerMetrics metrics = new PlayerMetrics(
                uuidStr,
                name,
                online,
                online && player.connection != null ? Math.max(0, player.connection.latency()) : 0,
                player.serverLevel().dimension().location().toString(),
                PlayerModeManager.getInstance().isRecordingMode(player) ? "RECORDING" : "PARTICIPANT",
                hasVisualMod,
                round2(player.getHealth()),
                round2(player.getMaxHealth()),
                player.experienceLevel,
                mobKills,
                playerKills,
                totalKills,
                deaths,
                kdRatio,
                playTimeSeconds,
                distanceMeters,
                damageDealt,
                jumps,
                skinHeadUrl,
                nowMs
        );
        trackedPlayers.put(player.getUUID(), metrics);
    }

    private synchronized void dispatchSnapshotAsync(MinecraftServer srv) {
        ensureSerializer();
        if (serializerExecutor == null || serializerExecutor.isShutdown()) {
            return;
        }

        List<TimeSeriesPoint> historyCopy = new ArrayList<>(history);
        List<PlayerMetrics> playersCopy = new ArrayList<>(trackedPlayers.values());
        playersCopy.sort(Comparator
                .comparing(PlayerMetrics::online).reversed()
                .thenComparing(Comparator.comparingInt(PlayerMetrics::totalKills).reversed())
                .thenComparing(Comparator.comparingLong(PlayerMetrics::playTimeSeconds).reversed()));

        double avgTps = 20.0;
        double avgMspt = 0.0;
        if (!historyCopy.isEmpty()) {
            double tpsSum = 0.0;
            double msptSum = 0.0;
            for (TimeSeriesPoint pt : historyCopy) {
                tpsSum += pt.tps();
                msptSum += pt.mspt();
            }
            avgTps = round2(tpsSum / historyCopy.size());
            avgMspt = round2(msptSum / historyCopy.size());
        }

        long totalMobKills = 0L;
        long totalPlayerKills = 0L;
        long totalDeaths = 0L;
        int visualModOnlinePlayers = 0;
        long onlinePingSum = 0L;
        int onlinePingCount = 0;
        int currentMaxPingMs = 0;
        for (PlayerMetrics pm : playersCopy) {
            totalMobKills += pm.mobKills();
            totalPlayerKills += pm.playerKills();
            totalDeaths += pm.deaths();
            if (pm.online()) {
                if (pm.hasVisualMod()) {
                    visualModOnlinePlayers++;
                }
                onlinePingSum += pm.pingMs();
                onlinePingCount++;
                if (pm.pingMs() > currentMaxPingMs) {
                    currentMaxPingMs = pm.pingMs();
                }
            }
        }
        double currentAveragePingMs = onlinePingCount > 0 ? round2(onlinePingSum / (double) onlinePingCount) : 0.0;

        double historyPingSum = 0.0;
        int historyPingCount = 0;
        for (TimeSeriesPoint pt : historyCopy) {
            if (pt.onlinePlayers() > 0) {
                historyPingSum += pt.averagePingMs();
                historyPingCount++;
            }
        }
        double historyAveragePingMs = historyPingCount > 0 ? round2(historyPingSum / historyPingCount) : currentAveragePingMs;

        long nowMs = System.currentTimeMillis();
        Runtime rt = Runtime.getRuntime();
        long heapUsedMb = (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L);
        long heapMaxMb = rt.maxMemory() / (1024L * 1024L);
        DiscordLinkConfig cfg = DiscordLinkConfig.INSTANCE;

        AnalyticsSummary summary = new AnalyticsSummary(
                cfg.statusServerName.get(),
                srv.getServerVersion(),
                EventStartManager.getInstance().isGameInProgress(),
                EventStartManager.getInstance().getEventStatus().name(),
                Math.max(0L, (nowMs - serverStartedEpochMs) / 1000L),
                srv.getPlayerCount(),
                srv.getMaxPlayers(),
                peakOnlinePlayers,
                playersCopy.size(),
                visualModOnlinePlayers,
                round2(ServerPerformanceTracker.getTps(srv)),
                avgTps,
                getSessionAverageTps(),
                round2(ServerPerformanceTracker.getMspt(srv)),
                avgMspt,
                currentAveragePingMs,
                historyAveragePingMs,
                currentMaxPingMs,
                totalMobKills,
                totalPlayerKills,
                totalDeaths,
                heapUsedMb,
                heapMaxMb,
                cfg.analyticsSampleIntervalSeconds.get(),
                nowMs
        );

        AnalyticsSnapshot snapshot = new AnalyticsSnapshot(summary, historyCopy, playersCopy);
        serializerExecutor.execute(() -> cachedJsonBytes.set(GSON.toJson(snapshot).getBytes(StandardCharsets.UTF_8)));
    }

    private void ensureSerializer() {
        if (serializerExecutor == null || serializerExecutor.isShutdown()) {
            serializerExecutor = Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "Namatsuri-Analytics-Serializer");
                t.setDaemon(true);
                return t;
            });
        }
    }

    private static double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    public record TimeSeriesPoint(
            long epochMs,
            double tps,
            double mspt,
            int onlinePlayers,
            double averagePingMs,
            int maxPingMs,
            long heapUsedMb,
            long heapMaxMb
    ) {
    }

    public record PlayerMetrics(
            String uuid,
            String name,
            boolean online,
            int pingMs,
            String dimension,
            String mode,
            boolean hasVisualMod,
            double health,
            double maxHealth,
            int expLevel,
            int mobKills,
            int playerKills,
            int totalKills,
            int deaths,
            double kdRatio,
            long playTimeSeconds,
            long distanceMeters,
            int damageDealt,
            int jumps,
            String skinHeadUrl,
            long lastSeenEpochMs
    ) {
    }

    public record AnalyticsSummary(
            String serverName,
            String mcVersion,
            boolean eventActive,
            String eventStatus,
            long uptimeSeconds,
            int onlinePlayers,
            int maxPlayers,
            int peakOnlinePlayers,
            int totalTrackedPlayers,
            int visualModOnlinePlayers,
            double currentTps,
            double averageTps,
            double sessionAverageTps,
            double currentMspt,
            double averageMspt,
            double currentAveragePingMs,
            double historyAveragePingMs,
            int currentMaxPingMs,
            long totalMobKills,
            long totalPlayerKills,
            long totalDeaths,
            long heapUsedMb,
            long heapMaxMb,
            int sampleIntervalSeconds,
            long generatedAtEpochMs
    ) {
    }

    public record AnalyticsSnapshot(
            AnalyticsSummary summary,
            List<TimeSeriesPoint> history,
            List<PlayerMetrics> players
    ) {
    }
}
