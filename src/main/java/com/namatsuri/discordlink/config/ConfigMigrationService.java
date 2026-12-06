package com.namatsuri.discordlink.config;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.namatsuri.discordlink.analytics.AnalyticsWebServer;
import com.namatsuri.discordlink.bridge.DiscordBridgeManager;
import com.namatsuri.discordlink.start.EventStartManager;
import com.namatsuri.discordlink.start.boss.BossEventManager;
import com.namatsuri.discordlink.tab.TabListManager;
import net.minecraft.server.MinecraftServer;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.ModConfigSpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * 旧バージョンの namatsuri_discord-common.toml および namatsuri_discord_state.json から
 * Botトークン・チャンネルID・TP範囲座標・既知プレイヤーUUID等を引き継ぐサービス。
 */
public final class ConfigMigrationService {
    private static final Logger LOGGER = LoggerFactory.getLogger(ConfigMigrationService.class);
    private static final ConfigMigrationService INSTANCE = new ConfigMigrationService();
    private static final Gson GSON = new Gson();
    private static final Type STRING_LIST_TYPE = new TypeToken<List<String>>() {}.getType();

    private ConfigMigrationService() {
    }

    public static ConfigMigrationService getInstance() {
        return INSTANCE;
    }

    public record MigrationReport(boolean success, String summary) {
    }

    /**
     * サーバー起動直後（StateStore.load() 後、各マネージャー起動前）に呼び出し、
     * トークンや座標が空の場合にバックアップ／oldフォルダから自動復旧する。
     */
    public void onServerStarted(MinecraftServer server) {
        Path configDir = FMLPaths.CONFIGDIR.get();
        if (DiscordLinkConfig.SPEC.isLoaded() && DiscordLinkConfig.INSTANCE.getBotToken().isEmpty()) {
            Path candidate = findBestBackupFile(configDir, ".toml", "namatsuri_discord-common");
            if (candidate != null) {
                int updated = importTomlFile(candidate, false);
                if (updated > 0) {
                    LOGGER.info("Auto-migrated {} config keys from backup TOML: {}", updated, candidate);
                }
            }
        }

        StateStore store = StateStore.getInstance();
        if (!store.hasTpAreaData() && store.getKnownPlayerCount() == 0) {
            Path candidate = findBestBackupFile(configDir, ".json", "namatsuri_discord_state");
            if (candidate != null) {
                StateStore.MergeResult res = store.mergeFromFile(candidate, false);
                if (res.success()) {
                    LOGGER.info("Auto-migrated state from backup JSON {}: tpArea={}, players={}",
                            candidate, res.tpAreaImported(), res.knownPlayersAdded());
                }
            }
        }
    }

    /**
     * 管理者コマンド (/event migrate-config または /discordlink migrate) から明示的に引き継ぎを実行する。
     */
    public MigrationReport migrateFromPath(MinecraftServer server, String rawPath) {
        Path configDir = FMLPaths.CONFIGDIR.get();
        List<String> notes = new ArrayList<>();
        boolean anySuccess = false;

        if (rawPath == null || rawPath.isBlank()) {
            Path toml = findBestBackupFile(configDir, ".toml", "namatsuri_discord-common");
            Path json = findBestBackupFile(configDir, ".json", "namatsuri_discord_state");
            if (toml != null) {
                int n = importTomlFile(toml, true);
                if (n > 0) {
                    anySuccess = true;
                    notes.add("TOML(" + toml.getFileName() + ": " + n + "項目)");
                }
            }
            if (json != null) {
                StateStore.MergeResult res = StateStore.getInstance().mergeFromFile(json, true);
                if (res.success()) {
                    anySuccess = true;
                    notes.add(formatMergeNote(json.getFileName().toString(), res));
                }
            }
        } else {
            Path target = resolveInputPath(configDir, rawPath.trim());
            if (target == null || !Files.exists(target)) {
                return new MigrationReport(false, "指定されたパスが見つかりません: " + rawPath);
            }
            if (Files.isDirectory(target)) {
                Path toml = target.resolve("namatsuri_discord-common.toml");
                Path json = target.resolve("namatsuri_discord_state.json");
                if (Files.exists(toml)) {
                    int n = importTomlFile(toml, true);
                    if (n > 0) {
                        anySuccess = true;
                        notes.add("TOML(" + n + "項目)");
                    }
                }
                if (Files.exists(json)) {
                    StateStore.MergeResult res = StateStore.getInstance().mergeFromFile(json, true);
                    if (res.success()) {
                        anySuccess = true;
                        notes.add(formatMergeNote("state.json", res));
                    }
                }
            } else {
                String name = target.getFileName().toString().toLowerCase();
                if (name.contains(".toml")) {
                    int n = importTomlFile(target, true);
                    if (n > 0) {
                        anySuccess = true;
                        notes.add("TOML(" + n + "項目)");
                    }
                } else if (name.contains(".json")) {
                    StateStore.MergeResult res = StateStore.getInstance().mergeFromFile(target, true);
                    if (res.success()) {
                        anySuccess = true;
                        notes.add(formatMergeNote(target.getFileName().toString(), res));
                    }
                } else {
                    return new MigrationReport(false, "未対応のファイル形式です（.toml / .json / フォルダを指定してください）");
                }
            }
        }

        if (!anySuccess) {
            return new MigrationReport(false, "引き継ぎ可能な旧config/バックアップが見つかりませんでした（config/old/ 等に配置してください）。");
        }

        if (server != null) {
            DiscordBridgeManager.getInstance().onConfigReloaded();
            EventStartManager.getInstance().onConfigReloaded();
            BossEventManager.getInstance().syncBossBarForAll(server);
            TabListManager.getInstance().onConfigReloaded();
            AnalyticsWebServer.getInstance().restartIfNeeded();
        }
        return new MigrationReport(true, "引き継ぎ完了: " + String.join(", ", notes));
    }

    private static String formatMergeNote(String fileName, StateStore.MergeResult res) {
        return String.format("State(%s: TP=%s, 初参加+%d, 拠点+%d, ボスプリセット+%d)",
                fileName, res.tpAreaImported() ? "済" : "なし",
                res.knownPlayersAdded(), res.homesImported(), res.presetsImported());
    }

    private static Path resolveInputPath(Path configDir, String raw) {
        Path direct = Path.of(raw);
        if (Files.exists(direct)) {
            return direct;
        }
        Path inConfig = configDir.resolve(raw);
        if (Files.exists(inConfig)) {
            return inConfig;
        }
        return direct;
    }

    private static Path findBestBackupFile(Path configDir, String ext, String prefix) {
        List<Path> candidates = new ArrayList<>();
        Path oldDir = configDir.resolve("old");
        addIfExists(candidates, oldDir.resolve(prefix + ext));
        addIfExists(candidates, configDir.resolve(prefix + ext + ".bak"));
        addIfExists(candidates, configDir.resolve(prefix + "-old" + ext));

        if (Files.isDirectory(configDir)) {
            try (Stream<Path> stream = Files.list(configDir)) {
                stream.filter(Files::isRegularFile)
                        .filter(p -> {
                            String n = p.getFileName().toString().toLowerCase();
                            return n.startsWith(prefix.toLowerCase())
                                    && (n.endsWith(".bak") || n.contains("-old"))
                                    && n.contains(ext);
                        })
                        .forEach(candidates::add);
            } catch (IOException ignored) {
            }
        }

        Optional<Path> newest = candidates.stream()
                .distinct()
                .max(Comparator.comparingLong(ConfigMigrationService::lastModifiedSafe));
        return newest.orElse(null);
    }

    private static void addIfExists(List<Path> list, Path p) {
        if (Files.exists(p) && Files.isRegularFile(p)) {
            list.add(p);
        }
    }

    private static long lastModifiedSafe(Path p) {
        try {
            FileTime t = Files.getLastModifiedTime(p);
            return t.toMillis();
        } catch (IOException e) {
            return 0L;
        }
    }

    private int importTomlFile(Path file, boolean overwriteAll) {
        if (!DiscordLinkConfig.SPEC.isLoaded()) {
            return 0;
        }
        try {
            Map<String, Map<String, String>> parsed = parseToml(file);
            int count = applyTomlValues(parsed, overwriteAll);
            if (count > 0) {
                DiscordLinkConfig.SPEC.save();
            }
            return count;
        } catch (Exception e) {
            LOGGER.warn("Failed to import TOML {}: {}", file, e.getMessage());
            return 0;
        }
    }

    private static Map<String, Map<String, String>> parseToml(Path file) throws IOException {
        Map<String, Map<String, String>> result = new LinkedHashMap<>();
        String currentSection = "";
        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);

        for (int idx = 0; idx < lines.size(); idx++) {
            String line = lines.get(idx);
            if (idx == 0 && !line.isEmpty() && line.charAt(0) == '\uFEFF') {
                line = line.substring(1);
            }
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                continue;
            }
            if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
                currentSection = trimmed.substring(1, trimmed.length() - 1).trim();
                result.computeIfAbsent(currentSection, k -> new LinkedHashMap<>());
                continue;
            }
            int eq = trimmed.indexOf('=');
            if (eq <= 0) {
                continue;
            }
            String key = trimmed.substring(0, eq).trim();
            String rawVal = stripTrailingComment(trimmed.substring(eq + 1).trim());
            result.computeIfAbsent(currentSection, k -> new LinkedHashMap<>()).put(key, rawVal);
        }
        return result;
    }

    private static String stripTrailingComment(String val) {
        boolean inQuotes = false;
        boolean escaped = false;
        int bracketDepth = 0;
        for (int i = 0; i < val.length(); i++) {
            char c = val.charAt(i);
            if (escaped) {
                escaped = false;
                continue;
            }
            if (c == '\\' && inQuotes) {
                escaped = true;
                continue;
            }
            if (c == '"') {
                inQuotes = !inQuotes;
            } else if (!inQuotes) {
                if (c == '[') bracketDepth++;
                else if (c == ']' && bracketDepth > 0) bracketDepth--;
                else if (c == '#' && bracketDepth == 0) {
                    return val.substring(0, i).trim();
                }
            }
        }
        return val.trim();
    }

    private int applyTomlValues(Map<String, Map<String, String>> parsed, boolean overwriteAll) {
        DiscordLinkConfig cfg = DiscordLinkConfig.INSTANCE;
        int updated = 0;

        Map<String, String> discord = parsed.getOrDefault("discord", Map.of());
        updated += setStr(cfg.botToken, discord.get("botToken"), overwriteAll);
        updated += setStr(cfg.defaultChannelId, discord.get("defaultChannelId"), overwriteAll);
        updated += setInt(cfg.requestTimeoutSeconds, discord.get("requestTimeoutSeconds"), 3, 60, overwriteAll);

        Map<String, String> chat = parsed.getOrDefault("chat", Map.of());
        updated += setBool(cfg.chatEnabled, chat.get("enabled"), overwriteAll);
        updated += setStr(cfg.chatChannelId, chat.get("channelId"), overwriteAll);
        updated += setBool(cfg.mcToDiscord, chat.get("mcToDiscord"), overwriteAll);
        updated += setBool(cfg.discordToMc, chat.get("discordToMc"), overwriteAll);
        updated += setStr(cfg.mcToDiscordFormat, chat.get("mcToDiscordFormat"), overwriteAll);
        updated += setStr(cfg.discordToMcFormat, chat.get("discordToMcFormat"), overwriteAll);
        updated += setBool(cfg.ignoreBotMessages, chat.get("ignoreBotMessages"), overwriteAll);
        updated += setBool(cfg.allowMentions, chat.get("allowMentions"), overwriteAll);
        updated += setBool(cfg.sendJoinLeaveMessages, chat.get("sendJoinLeaveMessages"), overwriteAll);
        updated += setStr(cfg.joinMessageFormat, chat.get("joinMessageFormat"), overwriteAll);
        updated += setStr(cfg.leaveMessageFormat, chat.get("leaveMessageFormat"), overwriteAll);
        updated += setStr(cfg.joinEmbedTitle, chat.get("joinEmbedTitle"), overwriteAll);
        updated += setStr(cfg.leaveEmbedTitle, chat.get("leaveEmbedTitle"), overwriteAll);
        updated += setStr(cfg.joinEmbedColor, chat.get("joinEmbedColor"), overwriteAll);
        updated += setStr(cfg.leaveEmbedColor, chat.get("leaveEmbedColor"), overwriteAll);
        updated += setStr(cfg.skinHeadUrlTemplate, chat.get("skinHeadUrlTemplate"), overwriteAll);

        Map<String, String> status = parsed.getOrDefault("status_embed", Map.of());
        updated += setBool(cfg.statusEnabled, status.get("enabled"), overwriteAll);
        updated += setStr(cfg.statusChannelId, status.get("channelId"), overwriteAll);
        updated += setStr(cfg.statusMessageId, status.get("messageId"), overwriteAll);
        updated += setStr(cfg.statusServerName, status.get("serverName"), overwriteAll);
        updated += setStr(cfg.statusOnlineTitle, status.get("onlineTitle"), overwriteAll);
        updated += setStr(cfg.statusOfflineTitle, status.get("offlineTitle"), overwriteAll);
        updated += setStr(cfg.statusOnlineDescription, status.get("onlineDescription"), overwriteAll);
        updated += setStr(cfg.statusOfflineDescription, status.get("offlineDescription"), overwriteAll);
        updated += setStr(cfg.statusOnlineColor, status.get("onlineColor"), overwriteAll);
        updated += setStr(cfg.statusOfflineColor, status.get("offlineColor"), overwriteAll);
        updated += setStr(cfg.statusFieldLabel, status.get("statusFieldLabel"), overwriteAll);
        updated += setStr(cfg.statusOnlineValue, status.get("onlineStatusValue"), overwriteAll);
        updated += setStr(cfg.statusOfflineValue, status.get("offlineStatusValue"), overwriteAll);
        updated += setStr(cfg.statusPlayersFieldLabel, status.get("playersFieldLabel"), overwriteAll);
        updated += setStr(cfg.statusPlayersValueFormat, status.get("playersValueFormat"), overwriteAll);
        updated += setBool(cfg.statusShowPlayerList, status.get("showPlayerList"), overwriteAll);
        updated += setStr(cfg.statusPlayerListFieldLabel, status.get("playerListFieldLabel"), overwriteAll);
        updated += setStr(cfg.statusFooterText, status.get("footerText"), overwriteAll);
        updated += setBool(cfg.statusShowTimestamp, status.get("showTimestamp"), overwriteAll);
        updated += setInt(cfg.statusUpdateIntervalSeconds, status.get("updateIntervalSeconds"), 10, 3600, overwriteAll);

        Map<String, String> startup = parsed.getOrDefault("startup_embed", Map.of());
        updated += setBool(cfg.startupEnabled, startup.get("enabled"), overwriteAll);
        updated += setStr(cfg.startupChannelId, startup.get("channelId"), overwriteAll);
        updated += setStr(cfg.startupContent, startup.get("content"), overwriteAll);
        updated += setStr(cfg.startupTitle, startup.get("title"), overwriteAll);
        updated += setStr(cfg.startupDescription, startup.get("description"), overwriteAll);
        updated += setStr(cfg.startupColor, startup.get("color"), overwriteAll);
        updated += setStr(cfg.startupUrl, startup.get("url"), overwriteAll);
        updated += setStr(cfg.startupAuthorName, startup.get("authorName"), overwriteAll);
        updated += setStr(cfg.startupAuthorIconUrl, startup.get("authorIconUrl"), overwriteAll);
        updated += setStr(cfg.startupThumbnailUrl, startup.get("thumbnailUrl"), overwriteAll);
        updated += setStr(cfg.startupImageUrl, startup.get("imageUrl"), overwriteAll);
        updated += setStr(cfg.startupFooterText, startup.get("footerText"), overwriteAll);
        updated += setStr(cfg.startupFooterIconUrl, startup.get("footerIconUrl"), overwriteAll);
        updated += setBool(cfg.startupShowTimestamp, startup.get("showTimestamp"), overwriteAll);
        updated += setList(cfg.startupFields, startup.get("fields"), overwriteAll);

        Map<String, String> start = parsed.getOrDefault("start", Map.of());
        updated += setStr(cfg.startTitle, start.get("title"), overwriteAll);
        updated += setStr(cfg.startSubtitle, start.get("subtitle"), overwriteAll);
        updated += setStr(cfg.startVanillaTitle, start.get("vanillaTitle"), overwriteAll);
        updated += setStr(cfg.startVanillaSubtitle, start.get("vanillaSubtitle"), overwriteAll);
        updated += setBool(cfg.startOpenModeSelectOnJoin, start.get("openModeSelectOnJoin"), overwriteAll);
        updated += setInt(cfg.startTitleFadeInTicks, start.get("titleFadeInTicks"), 0, 200, overwriteAll);
        updated += setInt(cfg.startTitleStayTicks, start.get("titleStayTicks"), 10, 600, overwriteAll);
        updated += setInt(cfg.startTitleFadeOutTicks, start.get("titleFadeOutTicks"), 0, 200, overwriteAll);
        updated += setBool(cfg.startPlaySound, start.get("playStartSound"), overwriteAll);
        updated += setBool(cfg.startHudBossBarEnabled, start.get("hudBossBarEnabled"), overwriteAll);
        updated += setStr(cfg.startHudBossBarText, start.get("hudBossBarText"), overwriteAll);
        updated += setStr(cfg.startHudBossBarColor, start.get("hudBossBarColor"), overwriteAll);
        updated += setStr(cfg.startHudBossBarOverlay, start.get("hudBossBarOverlay"), overwriteAll);
        updated += setBool(cfg.startHudSidebarEnabled, start.get("hudSidebarEnabled"), overwriteAll);
        updated += setStr(cfg.startHudSidebarTitle, start.get("hudSidebarTitle"), overwriteAll);
        updated += setList(cfg.startHudSidebarLines, start.get("hudSidebarLines"), overwriteAll);
        updated += setInt(cfg.startTpMaxAttempts, start.get("tpMaxAttempts"), 8, 512, overwriteAll);
        updated += setInt(cfg.startTpMinSpacingBlocks, start.get("tpMinSpacingBlocks"), 0, 64, overwriteAll);
        updated += setInt(cfg.startTpSafeYScanPadding, start.get("tpSafeYScanPadding"), 4, 128, overwriteAll);
        updated += setInt(cfg.startTpMinSurfaceY, start.get("tpMinSurfaceY"), -64, 319, overwriteAll);
        updated += setBool(cfg.startTpGiveBriefResistance, start.get("tpGiveBriefResistance"), overwriteAll);
        updated += setInt(cfg.startDayBoundaryHourJst, start.get("dayBoundaryHourJst"), 0, 23, overwriteAll);
        updated += setList(cfg.startTpExcludedPlayers, start.get("tpExcludedPlayers"), overwriteAll);
        updated += setStr(cfg.startChestMenuTitle, start.get("chestMenuTitle"), overwriteAll);
        updated += setList(cfg.startChestMenuGuideLines, start.get("chestMenuGuideLines"), overwriteAll);

        Map<String, String> welcome = parsed.getOrDefault("welcome", Map.of());
        updated += setBool(cfg.welcomeEnabled, welcome.get("enabled"), overwriteAll);
        updated += setBool(cfg.welcomeSuppressVanillaJoinLeave, welcome.get("suppressVanillaJoinLeave"), overwriteAll);
        updated += setStr(cfg.welcomeJoinBroadcastFormat, welcome.get("joinBroadcastFormat"), overwriteAll);
        updated += setStr(cfg.welcomeFirstJoinBroadcastFormat, welcome.get("firstJoinBroadcastFormat"), overwriteAll);
        updated += setStr(cfg.welcomeLeaveBroadcastFormat, welcome.get("leaveBroadcastFormat"), overwriteAll);
        updated += setBool(cfg.welcomePersonalEnabled, welcome.get("personalWelcomeEnabled"), overwriteAll);
        updated += setList(cfg.welcomePersonalLines, welcome.get("personalWelcomeLines"), overwriteAll);
        updated += setList(cfg.welcomePersonalFirstJoinLines, welcome.get("personalFirstJoinLines"), overwriteAll);
        updated += setBool(cfg.welcomePlayJoinSound, welcome.get("playJoinSound"), overwriteAll);

        Map<String, String> tab = parsed.getOrDefault("tab", Map.of());
        updated += setBool(cfg.tabEnabled, tab.get("enabled"), overwriteAll);
        updated += setInt(cfg.tabUpdateIntervalTicks, tab.get("updateIntervalTicks"), 5, 200, overwriteAll);
        updated += setList(cfg.tabHeaderLines, tab.get("headerLines"), overwriteAll);
        updated += setList(cfg.tabFooterLines, tab.get("footerLines"), overwriteAll);
        updated += setStr(cfg.tabPingDisplayMode, tab.get("pingDisplayMode"), overwriteAll);
        updated += setStr(cfg.tabPingSuffixFormat, tab.get("pingSuffixFormat"), overwriteAll);
        updated += setInt(cfg.tabPingGoodThresholdMs, tab.get("pingGoodThresholdMs"), 10, 500, overwriteAll);
        updated += setInt(cfg.tabPingWarnThresholdMs, tab.get("pingWarnThresholdMs"), 20, 2000, overwriteAll);
        updated += setStr(cfg.tabOpPrefix, tab.get("opPrefix"), overwriteAll);
        updated += setStr(cfg.tabOpSuffix, tab.get("opSuffix"), overwriteAll);
        updated += setStr(cfg.tabDefaultPrefix, tab.get("defaultPrefix"), overwriteAll);
        updated += setStr(cfg.tabDefaultSuffix, tab.get("defaultSuffix"), overwriteAll);
        updated += setBool(cfg.tabSortOpFirst, tab.get("sortOpFirst"), overwriteAll);
        updated += setBool(cfg.tabOverrideExistingTeams, tab.get("overrideExistingTeams"), overwriteAll);

        Map<String, String> visual = parsed.getOrDefault("visual_bridge", Map.of());
        updated += setBool(cfg.visualBridgeEnabled, visual.get("enabled"), overwriteAll);
        updated += setBool(cfg.visualBridgeHideVanillaHudForModdedClients, visual.get("hideVanillaHudForModdedClients"), overwriteAll);
        updated += setStr(cfg.visualBridgeAccentColorHex, visual.get("accentColorHex"), overwriteAll);
        updated += setInt(cfg.visualBridgeStartBannerDurationTicks, visual.get("startBannerDurationTicks"), 20, 400, overwriteAll);
        updated += setInt(cfg.visualBridgeWelcomeToastDurationTicks, visual.get("welcomeToastDurationTicks"), 20, 300, overwriteAll);
        updated += setInt(cfg.visualBridgeTeleportFlashDurationTicks, visual.get("teleportFlashDurationTicks"), 5, 100, overwriteAll);

        Map<String, String> analytics = parsed.getOrDefault("analytics", Map.of());
        updated += setBool(cfg.analyticsEnabled, analytics.get("enabled"), overwriteAll);
        updated += setStr(cfg.analyticsHost, analytics.get("host"), overwriteAll);
        updated += setInt(cfg.analyticsPort, analytics.get("port"), 1024, 65535, overwriteAll);
        updated += setInt(cfg.analyticsSampleIntervalSeconds, analytics.get("sampleIntervalSeconds"), 1, 60, overwriteAll);
        updated += setInt(cfg.analyticsHistorySize, analytics.get("historySize"), 30, 2880, overwriteAll);

        Map<String, String> boss = parsed.getOrDefault("boss_event", Map.of());
        updated += setBool(cfg.bossEventShowBossBarToRecordingMode, boss.get("showBossBarToRecordingMode"), overwriteAll);
        updated += setStr(cfg.bossEventWaitingBossBarText, boss.get("waitingBossBarText"), overwriteAll);
        updated += setStr(cfg.bossEventBattleBossBarText, boss.get("battleBossBarText"), overwriteAll);
        updated += setBool(cfg.bossEventDarkenScreen, boss.get("darkenScreen"), overwriteAll);

        if (!boss.isEmpty() && overwriteAll) {
            StateStore.BossEventPreset def = StateStore.getInstance().getBossPreset("default");
            if (def != null) {
                if (boss.containsKey("waitingBossBarText")) def.waitingBossBarText = cfg.bossEventWaitingBossBarText.get();
                if (boss.containsKey("battleBossBarText")) def.battleBossBarText = cfg.bossEventBattleBossBarText.get();
                if (boss.containsKey("darkenScreen")) def.darkenScreen = cfg.bossEventDarkenScreen.get();
                if (boss.containsKey("showBossBarToRecordingMode")) def.showBossBarToRecordingMode = cfg.bossEventShowBossBarToRecordingMode.get();
                StateStore.getInstance().saveBossPreset(def);
            }
        }

        Map<String, String> sleepVote = parsed.getOrDefault("sleep_vote", Map.of());
        updated += setBool(cfg.sleepVoteEnabled, sleepVote.get("enabled"), overwriteAll);
        updated += setInt(cfg.sleepVoteDurationSeconds, sleepVote.get("voteDurationSeconds"), 10, 300, overwriteAll);
        updated += setInt(cfg.sleepVoteInstantPassPercentage, sleepVote.get("instantPassPercentage"), 1, 100, overwriteAll);
        updated += setInt(cfg.sleepVoteCooldownSeconds, sleepVote.get("cooldownSeconds"), 5, 600, overwriteAll);
        updated += setBool(cfg.sleepVoteExcludeOpsFromTotal, sleepVote.get("excludeOpsFromTotal"), overwriteAll);

        Map<String, String> mowzies = parsed.getOrDefault("mowzies_compat", Map.of());
        updated += setBool(cfg.mowziesDisableMaskPlayerAttack, mowzies.get("disableMaskPlayerAttack"), overwriteAll);
        updated += setBool(cfg.mowziesShareBossAdvancements, mowzies.get("shareBossAdvancements"), overwriteAll);
        updated += setInt(cfg.mowziesAdvancementShareRadius, mowzies.get("advancementShareRadius"), 8, 512, overwriteAll);

        Map<String, String> pchest = parsed.getOrDefault("private_chest", Map.of());
        updated += setBool(cfg.privateChestEnabled, pchest.get("enabled"), overwriteAll);
        updated += setInt(cfg.privateChestMaxSlotsPerPlayer, pchest.get("maxSlotsPerPlayer"), 1, 27, overwriteAll);
        updated += setBool(cfg.privateChestBlockCarryOn, pchest.get("blockCarryOn"), overwriteAll);

        Map<String, String> cp = parsed.getOrDefault("checkpoint", Map.of());
        updated += setBool(cfg.checkpointOnlyDuringBossEvent, cp.get("onlyDuringBossEvent"), overwriteAll);
        updated += setBool(cfg.checkpointUpdateBossRespawn, cp.get("updateBossRespawn"), overwriteAll);

        Map<String, String> gameplay = parsed.getOrDefault("gameplay", Map.of());
        updated += setBool(cfg.sitEnabled, gameplay.get("sitEnabled"), overwriteAll);
        updated += setBool(cfg.preventFarmlandTrample, gameplay.get("preventFarmlandTrample"), overwriteAll);

        return updated;
    }

    private static int setStr(ModConfigSpec.ConfigValue<String> target, String rawVal, boolean overwriteAll) {
        if (rawVal == null) return 0;
        String val = parseStringValue(rawVal);
        if (val == null) return 0;
        if (!overwriteAll && target.get() != null && !target.get().isBlank()) {
            return 0;
        }
        target.set(val);
        return 1;
    }

    private static int setBool(ModConfigSpec.BooleanValue target, String rawVal, boolean overwriteAll) {
        if (rawVal == null || !overwriteAll) return 0;
        if ("true".equalsIgnoreCase(rawVal) || "false".equalsIgnoreCase(rawVal)) {
            target.set(Boolean.parseBoolean(rawVal));
            return 1;
        }
        return 0;
    }

    private static int setInt(ModConfigSpec.IntValue target, String rawVal, int min, int max, boolean overwriteAll) {
        if (rawVal == null || !overwriteAll) return 0;
        try {
            int v = Math.clamp(Integer.parseInt(rawVal.trim()), min, max);
            target.set(v);
            return 1;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static int setList(ModConfigSpec.ConfigValue<List<? extends String>> target, String rawVal, boolean overwriteAll) {
        if (rawVal == null || !overwriteAll) return 0;
        try {
            List<String> list = GSON.fromJson(rawVal, STRING_LIST_TYPE);
            if (list != null) {
                target.set(list);
                return 1;
            }
        } catch (Exception ignored) {
        }
        return 0;
    }

    private static String parseStringValue(String raw) {
        String s = raw.trim();
        if (s.startsWith("\"") && s.endsWith("\"") && s.length() >= 2) {
            try {
                return GSON.fromJson(s, String.class);
            } catch (Exception e) {
                return s.substring(1, s.length() - 1);
            }
        }
        return s;
    }
}
