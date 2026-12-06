package com.namatsuri.discordlink.start;

import com.namatsuri.discordlink.config.DiscordLinkConfig;
import com.namatsuri.discordlink.config.StateStore;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

/**
 * ワールドの playerdata 走査による既存メンバー認識、04:00 JST 区切りの初参加日・参加日履歴の記録、
 * およびランダムTP除外判定を担当するトラッカー。
 */
public final class PlayerJoinTracker {
    private static final Logger LOGGER = LoggerFactory.getLogger(PlayerJoinTracker.class);
    private static final ZoneId JST = ZoneId.of("Asia/Tokyo");
    private static final PlayerJoinTracker INSTANCE = new PlayerJoinTracker();

    private final Map<UUID, Boolean> pendingFirstJoinFlags = new ConcurrentHashMap<>();

    private PlayerJoinTracker() {
    }

    public static PlayerJoinTracker getInstance() {
        return INSTANCE;
    }

    public static int getBoundaryHourJst() {
        if (DiscordLinkConfig.SPEC.isLoaded()) {
            return Math.clamp(DiscordLinkConfig.INSTANCE.startDayBoundaryHourJst.get(), 0, 23);
        }
        return 4;
    }

    public static String formatLogicalDate(Instant instant) {
        int boundaryHour = getBoundaryHourJst();
        ZonedDateTime shifted = ZonedDateTime.ofInstant(instant, JST).minusHours(boundaryHour);
        return shifted.toLocalDate().toString();
    }

    public static String getTodayLogicalDate() {
        return formatLogicalDate(Instant.now());
    }

    /**
     * コマンド引数の "today" または "YYYY-MM-DD" を正規化して返す。不正なら null。
     */
    public static String parseDateArgument(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmed = raw.trim();
        if ("today".equalsIgnoreCase(trimmed) || "今日".equals(trimmed)) {
            return getTodayLogicalDate();
        }
        try {
            return LocalDate.parse(trimmed).toString();
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    /**
     * サーバー起動時に world/playerdata/*.dat 等を走査し、既存プレイヤーデータがある全員を
     * 「既存メンバー」として StateStore に登録し、未記録の初参加日を最古タイムスタンプから初期化する。
     */
    public void onServerStarted(MinecraftServer server) {
        pendingFirstJoinFlags.clear();
        if (server == null) {
            return;
        }
        Path playerDataDir = server.getWorldPath(LevelResource.PLAYER_DATA_DIR);
        if (!Files.isDirectory(playerDataDir)) {
            return;
        }
        Path statsDir = server.getWorldPath(LevelResource.PLAYER_STATS_DIR);
        Path advDir = server.getWorldPath(LevelResource.PLAYER_ADVANCEMENTS_DIR);

        Map<UUID, Long> oldestMsByUuid = new LinkedHashMap<>();

        try (Stream<Path> stream = Files.list(playerDataDir)) {
            stream.filter(Files::isRegularFile).forEach(file -> {
                String name = file.getFileName().toString();
                int dotIdx = name.indexOf('.');
                if (dotIdx != 36) {
                    return;
                }
                String uuidPart = name.substring(0, dotIdx);
                UUID uuid;
                try {
                    uuid = UUID.fromString(uuidPart);
                } catch (IllegalArgumentException ignored) {
                    return;
                }
                // .dat または .dat_old が存在するUUIDのみワールド既存プレイヤーとして扱う
                if (!Files.exists(playerDataDir.resolve(uuidPart + ".dat"))
                        && !Files.exists(playerDataDir.resolve(uuidPart + ".dat_old"))) {
                    return;
                }
                long ts = readEarliestTimestampMs(file);
                if (ts > 0L) {
                    oldestMsByUuid.merge(uuid, ts, Math::min);
                } else {
                    oldestMsByUuid.putIfAbsent(uuid, System.currentTimeMillis());
                }
            });
        } catch (IOException e) {
            LOGGER.warn("Failed to scan playerdata directory {}: {}", playerDataDir, e.getMessage());
        }

        for (UUID uuid : oldestMsByUuid.keySet()) {
            String u = uuid.toString();
            long statsTs = readEarliestTimestampMs(statsDir.resolve(u + ".json"));
            if (statsTs > 0L) {
                oldestMsByUuid.merge(uuid, statsTs, Math::min);
            }
            long advTs = readEarliestTimestampMs(advDir.resolve(u + ".json"));
            if (advTs > 0L) {
                oldestMsByUuid.merge(uuid, advTs, Math::min);
            }
        }

        if (!oldestMsByUuid.isEmpty()) {
            Map<UUID, String> dateMap = new LinkedHashMap<>();
            for (Map.Entry<UUID, Long> e : oldestMsByUuid.entrySet()) {
                dateMap.put(e.getKey(), formatLogicalDate(Instant.ofEpochMilli(e.getValue())));
            }
            int added = StateStore.getInstance().registerExistingPlayersFromDisk(dateMap);
            if (added > 0) {
                LOGGER.info("Registered {} pre-existing playerdata member(s) into StateStore", added);
            }
        }
    }

    /**
     * PlayerList#placeNewPlayer の先頭（.dat 生成・保存前）に呼び出し、真の初参加かどうかを確定させる。
     */
    public void onPrePlaceNewPlayer(MinecraftServer server, UUID uuid) {
        if (server == null || uuid == null) {
            return;
        }
        Path datFile = server.getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(uuid + ".dat");
        Path datOldFile = server.getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(uuid + ".dat_old");
        boolean existedOnDisk = Files.exists(datFile) || Files.exists(datOldFile);
        boolean existedInStore = StateStore.getInstance().isKnownPlayer(uuid);

        boolean isTrueFirstJoin = !existedOnDisk && !existedInStore;
        String today = getTodayLogicalDate();

        if (!isTrueFirstJoin && StateStore.getInstance().getPlayerFirstJoinDate(uuid).isEmpty()) {
            // ディスクには既にあったが初参加日が未記録だった場合は既存ファイルの最古日時を優先
            long earliest = Math.min(
                    positiveOrMax(readEarliestTimestampMs(datFile)),
                    positiveOrMax(readEarliestTimestampMs(datOldFile))
            );
            long statsTs = readEarliestTimestampMs(server.getWorldPath(LevelResource.PLAYER_STATS_DIR).resolve(uuid + ".json"));
            if (statsTs > 0L) {
                earliest = Math.min(earliest, statsTs);
            }
            if (earliest < Long.MAX_VALUE) {
                StateStore.getInstance().registerExistingPlayersFromDisk(
                        Map.of(uuid, formatLogicalDate(Instant.ofEpochMilli(earliest)))
                );
            }
        }

        StateStore.getInstance().recordPlayerLogin(uuid, today, isTrueFirstJoin);
        pendingFirstJoinFlags.put(uuid, isTrueFirstJoin);
    }

    public boolean consumeIsFirstJoin(ServerPlayer player) {
        if (player == null) {
            return false;
        }
        Boolean flag = pendingFirstJoinFlags.remove(player.getUUID());
        if (flag != null) {
            return flag;
        }
        return StateStore.getInstance().markPlayerJoinedIfNew(player.getUUID());
    }

    public boolean isTodayFirstJoin(UUID uuid) {
        return isFirstJoinOnDate(uuid, getTodayLogicalDate());
    }

    public boolean isFirstJoinOnDate(UUID uuid, String logicalDate) {
        if (uuid == null || logicalDate == null || logicalDate.isBlank()) {
            return false;
        }
        return logicalDate.equals(StateStore.getInstance().getPlayerFirstJoinDate(uuid));
    }

    public boolean hasJoinedOnDate(UUID uuid, String logicalDate) {
        if (uuid == null || logicalDate == null || logicalDate.isBlank()) {
            return false;
        }
        Set<String> joinDates = StateStore.getInstance().getPlayerJoinDates(uuid);
        return joinDates.contains(logicalDate) || isFirstJoinOnDate(uuid, logicalDate);
    }

    public boolean isExistingBeforeToday(UUID uuid) {
        if (uuid == null) {
            return false;
        }
        if (!StateStore.getInstance().isKnownPlayer(uuid)) {
            return false;
        }
        String firstDate = StateStore.getInstance().getPlayerFirstJoinDate(uuid);
        String today = getTodayLogicalDate();
        return !firstDate.isEmpty() && !firstDate.equals(today);
    }

    /**
     * いかなる時でもランダムTPを行わないプレイヤー（OP / クリエイティブ・スペクテイター / 個別除外リスト）か判定。
     */
    public boolean isExcludedFromRandomTp(ServerPlayer player) {
        if (player == null) {
            return true;
        }
        if (player.hasPermissions(2)) {
            return true;
        }
        MinecraftServer server = player.getServer();
        if (server != null && server.getPlayerList().isOp(player.getGameProfile())) {
            return true;
        }
        GameType mode = player.gameMode.getGameModeForPlayer();
        if (mode == GameType.CREATIVE || mode == GameType.SPECTATOR) {
            return true;
        }
        UUID uuid = player.getUUID();
        String name = player.getGameProfile().getName();
        if (StateStore.getInstance().isTpExcludedInStore(uuid, name)) {
            return true;
        }
        if (DiscordLinkConfig.SPEC.isLoaded()) {
            List<? extends String> cfgList = DiscordLinkConfig.INSTANCE.startTpExcludedPlayers.get();
            String uuidLower = uuid.toString().toLowerCase(Locale.ROOT);
            String nameLower = name == null ? "" : name.trim().toLowerCase(Locale.ROOT);
            for (String raw : cfgList) {
                if (raw == null || raw.isBlank()) {
                    continue;
                }
                String norm = raw.trim().toLowerCase(Locale.ROOT);
                if (norm.equals(uuidLower) || (!nameLower.isEmpty() && norm.equals(nameLower))) {
                    return true;
                }
            }
        }
        return false;
    }

    private static long positiveOrMax(long v) {
        return v > 0L ? v : Long.MAX_VALUE;
    }

    private static long readEarliestTimestampMs(Path path) {
        if (path == null || !Files.exists(path)) {
            return 0L;
        }
        try {
            BasicFileAttributes attrs = Files.readAttributes(path, BasicFileAttributes.class);
            long creation = attrs.creationTime() != null ? attrs.creationTime().toMillis() : 0L;
            long modified = attrs.lastModifiedTime() != null ? attrs.lastModifiedTime().toMillis() : 0L;
            if (creation > 0L && modified > 0L) {
                return Math.min(creation, modified);
            }
            return Math.max(creation, modified);
        } catch (IOException e) {
            return 0L;
        }
    }
}
