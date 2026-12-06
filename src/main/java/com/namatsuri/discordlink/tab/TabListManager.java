package com.namatsuri.discordlink.tab;

import com.namatsuri.discordlink.config.DiscordLinkConfig;
import com.namatsuri.discordlink.util.TextFormatUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundTabListPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ServerScoreboard;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.ScoreAccess;
import net.minecraft.world.scores.criteria.ObjectiveCriteria;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * NEZNAMY/TAB を参考にした TABリスト（Header/Footer、Ping表示、OP/一般プレフィックス、OP最上部ソート）マネージャー。
 */
public final class TabListManager {
    private static final TabListManager INSTANCE = new TabListManager();
    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final String PING_OBJECTIVE_NAME = "namatsuri_ping";
    private static final String TEAM_OP = "000_nm_op";
    private static final String TEAM_MEMBER = "010_nm_mem";

    private final Map<UUID, String> lastHeaderFooterCache = new HashMap<>();
    private final Map<UUID, String> lastTabNameCache = new HashMap<>();
    private MinecraftServer server;
    private int tickCounter = 0;

    private TabListManager() {
    }

    public static TabListManager getInstance() {
        return INSTANCE;
    }

    public void onServerStarted(MinecraftServer server) {
        this.server = server;
        this.tickCounter = 0;
        lastHeaderFooterCache.clear();
        lastTabNameCache.clear();
        refreshAll(server);
    }

    public void onServerStopping(MinecraftServer server) {
        cleanupScoreboardElements(server);
        lastHeaderFooterCache.clear();
        lastTabNameCache.clear();
        this.server = null;
    }

    public void onServerTick(MinecraftServer server) {
        if (!DiscordLinkConfig.SPEC.isLoaded() || !DiscordLinkConfig.INSTANCE.tabEnabled.get()) {
            return;
        }
        tickCounter++;
        int interval = Math.max(5, DiscordLinkConfig.INSTANCE.tabUpdateIntervalTicks.get());
        if (tickCounter >= interval) {
            tickCounter = 0;
            refreshAll(server);
        }
    }

    public void onPlayerJoin(ServerPlayer player) {
        if (player == null) {
            return;
        }
        lastHeaderFooterCache.remove(player.getUUID());
        lastTabNameCache.remove(player.getUUID());
        MinecraftServer srv = player.getServer();
        if (srv != null) {
            refreshAll(srv);
        }
    }

    public void onPlayerLeave(ServerPlayer player) {
        if (player == null) {
            return;
        }
        lastHeaderFooterCache.remove(player.getUUID());
        lastTabNameCache.remove(player.getUUID());
    }

    public void onConfigReloaded() {
        lastHeaderFooterCache.clear();
        lastTabNameCache.clear();
        if (server != null) {
            refreshAll(server);
        }
    }

    public void onTabListNameFormat(PlayerEvent.TabListNameFormat event) {
        if (!DiscordLinkConfig.SPEC.isLoaded() || !DiscordLinkConfig.INSTANCE.tabEnabled.get()) {
            return;
        }
        if (event.getEntity() instanceof ServerPlayer player) {
            String raw = buildTabRowRaw(player);
            lastTabNameCache.put(player.getUUID(), raw);
            event.setDisplayName(TextFormatUtil.parse(raw));
        }
    }

    public void refreshAll(MinecraftServer server) {
        if (server == null || !DiscordLinkConfig.SPEC.isLoaded()) {
            return;
        }
        DiscordLinkConfig cfg = DiscordLinkConfig.INSTANCE;
        if (!cfg.tabEnabled.get()) {
            cleanupScoreboardElements(server);
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                player.connection.send(new ClientboundTabListPacket(Component.empty(), Component.empty()));
                player.refreshTabListName();
            }
            return;
        }

        double mspt = ServerPerformanceTracker.getMspt(server);
        double tps = ServerPerformanceTracker.getTps(server);
        String msptStr = String.format("%.1f", mspt);
        String tpsStr = String.format("%.1f", tps);
        String onlineStr = String.valueOf(server.getPlayerCount());
        String maxStr = String.valueOf(server.getMaxPlayers());
        String timeStr = LocalTime.now().format(TIME_FORMATTER);
        String serverName = cfg.statusServerName.get();

        String pingMode = cfg.tabPingDisplayMode.get() == null ? "SUFFIX" : cfg.tabPingDisplayMode.get().trim().toUpperCase();
        boolean useObjective = "LIST_OBJECTIVE".equals(pingMode) || "BOTH".equals(pingMode);

        if (useObjective) {
            updatePingObjective(server);
        } else {
            removePingObjective(server);
        }

        if (cfg.tabSortOpFirst.get()) {
            updateSortTeams(server, cfg.tabOverrideExistingTeams.get());
        } else {
            removeSortTeams(server);
        }

        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            updateHeaderFooter(player, cfg, onlineStr, maxStr, tpsStr, msptStr, serverName, timeStr);

            String expectedRowRaw = buildTabRowRaw(player);
            String prevRowRaw = lastTabNameCache.get(player.getUUID());
            if (!expectedRowRaw.equals(prevRowRaw)) {
                player.refreshTabListName();
            }
        }
    }

    private void updateHeaderFooter(
            ServerPlayer player,
            DiscordLinkConfig cfg,
            String onlineStr,
            String maxStr,
            String tpsStr,
            String msptStr,
            String serverName,
            String timeStr
    ) {
        int ping = Math.max(0, player.connection.latency());
        String pingColored = TextFormatUtil.formatPingColored(
                ping,
                cfg.tabPingGoodThresholdMs.get(),
                cfg.tabPingWarnThresholdMs.get()
        );
        String worldName = player.serverLevel().dimension().location().toString();
        String playerName = player.getName().getString();

        List<String> headerResolved = resolveLines(cfg.tabHeaderLines.get(), playerName, worldName, onlineStr, maxStr, ping, pingColored, tpsStr, msptStr, serverName, timeStr);
        List<String> footerResolved = resolveLines(cfg.tabFooterLines.get(), playerName, worldName, onlineStr, maxStr, ping, pingColored, tpsStr, msptStr, serverName, timeStr);

        String cacheKey = String.join("\n", headerResolved) + "\u0000" + String.join("\n", footerResolved);
        String prev = lastHeaderFooterCache.get(player.getUUID());
        if (!cacheKey.equals(prev)) {
            lastHeaderFooterCache.put(player.getUUID(), cacheKey);
            Component header = TextFormatUtil.parseLines(headerResolved);
            Component footer = TextFormatUtil.parseLines(footerResolved);
            player.connection.send(new ClientboundTabListPacket(header, footer));
        }
    }

    private String buildTabRowRaw(ServerPlayer player) {
        DiscordLinkConfig cfg = DiscordLinkConfig.INSTANCE;
        boolean isOp = player.hasPermissions(2);
        String prefix = isOp ? cfg.tabOpPrefix.get() : cfg.tabDefaultPrefix.get();
        String suffix = isOp ? cfg.tabOpSuffix.get() : cfg.tabDefaultSuffix.get();

        String pingMode = cfg.tabPingDisplayMode.get() == null ? "SUFFIX" : cfg.tabPingDisplayMode.get().trim().toUpperCase();
        boolean showPingSuffix = "SUFFIX".equals(pingMode) || "BOTH".equals(pingMode);

        String pingPart = "";
        if (showPingSuffix) {
            int ping = Math.max(0, player.connection.latency());
            String pingColored = TextFormatUtil.formatPingColored(
                    ping,
                    cfg.tabPingGoodThresholdMs.get(),
                    cfg.tabPingWarnThresholdMs.get()
            );
            pingPart = cfg.tabPingSuffixFormat.get()
                    .replace("{ping}", String.valueOf(ping))
                    .replace("{ping_colored}", pingColored);
        }

        return (prefix == null ? "" : prefix)
                + player.getName().getString()
                + (suffix == null ? "" : suffix)
                + pingPart;
    }

    private void updatePingObjective(MinecraftServer server) {
        ServerScoreboard scoreboard = server.getScoreboard();
        Objective objective = scoreboard.getObjective(PING_OBJECTIVE_NAME);
        if (objective == null) {
            objective = scoreboard.addObjective(
                    PING_OBJECTIVE_NAME,
                    ObjectiveCriteria.DUMMY,
                    Component.literal("Ping"),
                    ObjectiveCriteria.RenderType.INTEGER,
                    false,
                    null
            );
        }
        if (scoreboard.getDisplayObjective(DisplaySlot.LIST) != objective) {
            scoreboard.setDisplayObjective(DisplaySlot.LIST, objective);
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            ScoreAccess score = scoreboard.getOrCreatePlayerScore(player, objective);
            score.set(Math.max(0, player.connection.latency()));
        }
    }

    private void removePingObjective(MinecraftServer server) {
        ServerScoreboard scoreboard = server.getScoreboard();
        Objective objective = scoreboard.getObjective(PING_OBJECTIVE_NAME);
        if (objective != null) {
            if (scoreboard.getDisplayObjective(DisplaySlot.LIST) == objective) {
                scoreboard.setDisplayObjective(DisplaySlot.LIST, null);
            }
            scoreboard.removeObjective(objective);
        }
    }

    private void updateSortTeams(MinecraftServer server, boolean overrideExisting) {
        ServerScoreboard scoreboard = server.getScoreboard();
        PlayerTeam opTeam = scoreboard.getPlayerTeam(TEAM_OP);
        if (opTeam == null) {
            opTeam = scoreboard.addPlayerTeam(TEAM_OP);
        }
        PlayerTeam memTeam = scoreboard.getPlayerTeam(TEAM_MEMBER);
        if (memTeam == null) {
            memTeam = scoreboard.addPlayerTeam(TEAM_MEMBER);
        }

        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            String name = player.getScoreboardName();
            PlayerTeam current = scoreboard.getPlayersTeam(name);
            if (!overrideExisting && current != null && current != opTeam && current != memTeam) {
                continue;
            }
            PlayerTeam target = player.hasPermissions(2) ? opTeam : memTeam;
            if (current != target) {
                scoreboard.addPlayerToTeam(name, target);
            }
        }
    }

    private void removeSortTeams(MinecraftServer server) {
        ServerScoreboard scoreboard = server.getScoreboard();
        PlayerTeam opTeam = scoreboard.getPlayerTeam(TEAM_OP);
        if (opTeam != null) {
            scoreboard.removePlayerTeam(opTeam);
        }
        PlayerTeam memTeam = scoreboard.getPlayerTeam(TEAM_MEMBER);
        if (memTeam != null) {
            scoreboard.removePlayerTeam(memTeam);
        }
    }

    private void cleanupScoreboardElements(MinecraftServer server) {
        if (server == null) {
            return;
        }
        removePingObjective(server);
        removeSortTeams(server);
    }

    private static List<String> resolveLines(
            List<? extends String> rawLines,
            String playerName,
            String worldName,
            String onlineStr,
            String maxStr,
            int ping,
            String pingColored,
            String tpsStr,
            String msptStr,
            String serverName,
            String timeStr
    ) {
        if (rawLines == null || rawLines.isEmpty()) {
            return List.of();
        }
        String pingStr = String.valueOf(ping);
        return rawLines.stream()
                .map(line -> (line == null ? "" : line)
                        .replace("{player}", playerName)
                        .replace("{world}", worldName)
                        .replace("{online}", onlineStr)
                        .replace("{max}", maxStr)
                        .replace("{ping}", pingStr)
                        .replace("{ping_colored}", pingColored)
                        .replace("{tps}", tpsStr)
                        .replace("{mspt}", msptStr)
                        .replace("{server_name}", serverName)
                        .replace("{time}", timeStr))
                .toList();
    }
}
