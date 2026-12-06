package com.namatsuri.discordlink.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.minecraft.core.BlockPos;
import net.neoforged.fml.loading.FMLPaths;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * ステータス Embed のメッセージID・TP範囲座標・初参加済みUUID・日数・ボスイベント状態等を永続化するストア。
 * config/namatsuri_discord_state.json に保存されます。
 */
public final class StateStore {
    public enum EventStatus {
        IDLE,
        RUNNING,
        PAUSED,
        BOSS_PREPARING,
        BOSS_BATTLE
    }

    private static final Logger LOGGER = LoggerFactory.getLogger(StateStore.class);
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final StateStore INSTANCE = new StateStore();
    public static final int CURRENT_SCHEMA_VERSION = 3;

    private final Path stateFile;
    private StateData data = new StateData();
    private boolean loaded = false;

    public StateStore() {
        this.stateFile = FMLPaths.CONFIGDIR.get().resolve("namatsuri_discord_state.json");
    }

    public static StateStore getInstance() {
        return INSTANCE;
    }

    public synchronized void load() {
        if (!Files.exists(stateFile)) {
            this.data = new StateData();
            this.data.schemaVersion = CURRENT_SCHEMA_VERSION;
            this.data.eventStatus = EventStatus.RUNNING.name();
            this.data.eventStartedAtEpochMs = System.currentTimeMillis();
            normalizeDataLocked(this.data);
            ensureDefaultBossPresetLocked();
            this.loaded = true;
            save();
            return;
        }
        try {
            String json = Files.readString(stateFile, StandardCharsets.UTF_8);
            StateData loadedData = GSON.fromJson(json, StateData.class);
            this.data = loadedData != null ? loadedData : new StateData();
            int loadedVersion = this.data.schemaVersion;
            normalizeDataLocked(this.data);
            ensureDefaultBossPresetLocked();
            if (loadedVersion < CURRENT_SCHEMA_VERSION) {
                backupFileQuietly(stateFile, stateFile.resolveSibling("namatsuri_discord_state.json.v" + loadedVersion + ".bak"));
                this.data.schemaVersion = CURRENT_SCHEMA_VERSION;
                save();
                LOGGER.info("Migrated state file {} from schema v{} to v{}", stateFile.getFileName(), loadedVersion, CURRENT_SCHEMA_VERSION);
            }
        } catch (Exception e) {
            LOGGER.warn("Failed to load state file {}: {}", stateFile, e.getMessage());
            backupFileQuietly(stateFile, stateFile.resolveSibling("namatsuri_discord_state.json.corrupt-" + System.currentTimeMillis() + ".bak"));
            this.data = new StateData();
            this.data.schemaVersion = CURRENT_SCHEMA_VERSION;
            ensureDefaultBossPresetLocked();
        }
        this.loaded = true;
    }

    private static void normalizeDataLocked(StateData d) {
        if (d.tpArea == null) d.tpArea = new TpAreaData();
        if (d.knownPlayerUuids == null) d.knownPlayerUuids = new HashSet<>();
        if (d.playerFirstJoinDates == null) d.playerFirstJoinDates = new LinkedHashMap<>();
        if (d.playerJoinDates == null) d.playerJoinDates = new LinkedHashMap<>();
        if (d.tpExcludedEntries == null) d.tpExcludedEntries = new LinkedHashSet<>();
        if (d.eventStatus == null || d.eventStatus.isBlank()) d.eventStatus = EventStatus.RUNNING.name();
        if (d.dayCount < 1 || d.dayCount > 3) d.dayCount = 1;
        if (d.bossEvent == null) d.bossEvent = new BossEventData();
        if (d.bossEvent.savedParticipants == null) d.bossEvent.savedParticipants = new LinkedHashMap<>();
        if (d.bossEvent.pendingRestores == null) d.bossEvent.pendingRestores = new LinkedHashMap<>();
        if (d.bossEvent.lateJoinSpectators == null) d.bossEvent.lateJoinSpectators = new LinkedHashSet<>();
        if (d.bossEvent.lastBossParticipantUuids == null) d.bossEvent.lastBossParticipantUuids = new LinkedHashSet<>();
        if (d.bossEvent.activePresetId == null || d.bossEvent.activePresetId.isBlank()) d.bossEvent.activePresetId = "default";
        if (d.bossEvent.teaserPresetId == null || d.bossEvent.teaserPresetId.isBlank()) d.bossEvent.teaserPresetId = "default";
        if (d.bossEvent.savedDoorBlocks == null) d.bossEvent.savedDoorBlocks = new ArrayList<>();
        if (d.gameParticipantUuids == null) d.gameParticipantUuids = new LinkedHashSet<>();
        if (d.imeDisabledPlayers == null) d.imeDisabledPlayers = new HashSet<>();
        if (d.imeKanjiDisabledPlayers == null) d.imeKanjiDisabledPlayers = new HashSet<>();
        if (d.sitDisabledPlayers == null) d.sitDisabledPlayers = new HashSet<>();
        if (d.homes == null) d.homes = new LinkedHashMap<>();
        if (d.mainHomeKey == null) d.mainHomeKey = "";
        if (d.pendingFirstJoinStartUuids == null) d.pendingFirstJoinStartUuids = new LinkedHashSet<>();
        if (d.bossPresets == null) d.bossPresets = new LinkedHashMap<>();
        if (d.activeBossPresetId == null || d.activeBossPresetId.isBlank()) d.activeBossPresetId = "default";
        if (d.initialSpawn == null) d.initialSpawn = new SpawnPointData();
        if (d.defaultRespawn == null) d.defaultRespawn = new SpawnPointData();
        if (d.playerRewardBoxes == null) d.playerRewardBoxes = new LinkedHashMap<>();
        if (d.privateChests == null) d.privateChests = new LinkedHashMap<>();
    }

    private static void backupFileQuietly(Path src, Path dst) {
        try {
            if (Files.exists(src) && !Files.exists(dst)) {
                Files.copy(src, dst);
            }
        } catch (IOException ignored) {
        }
    }

    private void ensureDefaultBossPresetLocked() {
        if (data.bossPresets == null) {
            data.bossPresets = new LinkedHashMap<>();
        }
        if (data.bossPresets.isEmpty()) {
            BossEventPreset def = BossEventPreset.createDefault("default");
            if (DiscordLinkConfig.SPEC.isLoaded()) {
                def.waitingBossBarText = DiscordLinkConfig.INSTANCE.bossEventWaitingBossBarText.get();
                def.battleBossBarText = DiscordLinkConfig.INSTANCE.bossEventBattleBossBarText.get();
                def.darkenScreen = DiscordLinkConfig.INSTANCE.bossEventDarkenScreen.get();
                def.showBossBarToRecordingMode = DiscordLinkConfig.INSTANCE.bossEventShowBossBarToRecordingMode.get();
            }
            data.bossPresets.put("default", def);
            data.activeBossPresetId = "default";
        } else {
            for (Map.Entry<String, BossEventPreset> entry : data.bossPresets.entrySet()) {
                if (entry.getValue() != null) {
                    entry.getValue().normalize(entry.getKey());
                }
            }
            if (!data.bossPresets.containsKey(data.activeBossPresetId)) {
                data.activeBossPresetId = data.bossPresets.keySet().iterator().next();
            }
        }
    }

    private void ensureLoaded() {
        if (!loaded) {
            load();
        }
    }

    public synchronized void save() {
        try {
            Path parent = stateFile.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.writeString(stateFile, GSON.toJson(data), StandardCharsets.UTF_8);
        } catch (IOException e) {
            LOGGER.warn("Failed to save state file {}: {}", stateFile, e.getMessage());
        }
    }

    public synchronized String getStatusMessageId(String expectedChannelId) {
        ensureLoaded();
        if (expectedChannelId == null || expectedChannelId.isBlank()) {
            return "";
        }
        if (!expectedChannelId.equals(data.statusChannelId)) {
            return "";
        }
        return data.statusMessageId == null ? "" : data.statusMessageId.trim();
    }

    public synchronized void setStatusMessage(String channelId, String messageId) {
        ensureLoaded();
        data.statusChannelId = channelId == null ? "" : channelId.trim();
        data.statusMessageId = messageId == null ? "" : messageId.trim();
        save();
    }

    public synchronized void clearStatusMessage() {
        ensureLoaded();
        data.statusChannelId = "";
        data.statusMessageId = "";
        save();
    }

    public synchronized void setTpPos1(String dimension, BlockPos pos) {
        ensureLoaded();
        if (data.tpArea == null) {
            data.tpArea = new TpAreaData();
        }
        String dim = dimension == null ? "" : dimension.trim();
        if (!dim.equals(data.tpArea.dimension)) {
            data.tpArea.hasPos2 = false;
        }
        data.tpArea.dimension = dim;
        data.tpArea.hasPos1 = true;
        data.tpArea.pos1X = pos.getX();
        data.tpArea.pos1Y = pos.getY();
        data.tpArea.pos1Z = pos.getZ();
        save();
    }

    public synchronized void setTpPos2(String dimension, BlockPos pos) {
        ensureLoaded();
        if (data.tpArea == null) {
            data.tpArea = new TpAreaData();
        }
        String dim = dimension == null ? "" : dimension.trim();
        if (!dim.equals(data.tpArea.dimension)) {
            data.tpArea.hasPos1 = false;
        }
        data.tpArea.dimension = dim;
        data.tpArea.hasPos2 = true;
        data.tpArea.pos2X = pos.getX();
        data.tpArea.pos2Y = pos.getY();
        data.tpArea.pos2Z = pos.getZ();
        save();
    }

    public synchronized void clearTpArea() {
        ensureLoaded();
        data.tpArea = new TpAreaData();
        save();
    }

    public synchronized TpAreaSnapshot getTpArea() {
        ensureLoaded();
        TpAreaData area = data.tpArea != null ? data.tpArea : new TpAreaData();
        return new TpAreaSnapshot(
                area.dimension == null ? "" : area.dimension,
                area.hasPos1, area.pos1X, area.pos1Y, area.pos1Z,
                area.hasPos2, area.pos2X, area.pos2Y, area.pos2Z
        );
    }

    public synchronized boolean isKnownPlayer(UUID uuid) {
        ensureLoaded();
        return uuid != null && data.knownPlayerUuids != null && data.knownPlayerUuids.contains(uuid.toString());
    }

    public synchronized boolean markPlayerJoinedIfNew(UUID uuid) {
        ensureLoaded();
        if (uuid == null) {
            return false;
        }
        if (data.knownPlayerUuids == null) {
            data.knownPlayerUuids = new HashSet<>();
        }
        boolean added = data.knownPlayerUuids.add(uuid.toString());
        if (added) {
            save();
        }
        return added;
    }

    public synchronized int registerExistingPlayersFromDisk(Map<UUID, String> diskPlayersOldestDate) {
        ensureLoaded();
        if (diskPlayersOldestDate == null || diskPlayersOldestDate.isEmpty()) {
            return 0;
        }
        boolean changed = false;
        int newlyKnown = 0;
        for (Map.Entry<UUID, String> entry : diskPlayersOldestDate.entrySet()) {
            if (entry.getKey() == null) {
                continue;
            }
            String uuidStr = entry.getKey().toString();
            String date = entry.getValue() == null ? "" : entry.getValue().trim();
            if (data.knownPlayerUuids.add(uuidStr)) {
                changed = true;
                newlyKnown++;
            }
            if (!date.isEmpty()) {
                if (!data.playerFirstJoinDates.containsKey(uuidStr) || data.playerFirstJoinDates.get(uuidStr).isBlank()) {
                    data.playerFirstJoinDates.put(uuidStr, date);
                    changed = true;
                }
                Set<String> dates = data.playerJoinDates.computeIfAbsent(uuidStr, k -> new LinkedHashSet<>());
                if (dates.add(date)) {
                    changed = true;
                }
            }
        }
        if (changed) {
            save();
        }
        return newlyKnown;
    }

    public synchronized void recordPlayerLogin(UUID uuid, String logicalDate, boolean isTrueFirstJoin) {
        ensureLoaded();
        if (uuid == null) {
            return;
        }
        String uuidStr = uuid.toString();
        String date = logicalDate == null ? "" : logicalDate.trim();
        boolean changed = data.knownPlayerUuids.add(uuidStr);
        if (!date.isEmpty()) {
            if (isTrueFirstJoin || !data.playerFirstJoinDates.containsKey(uuidStr) || data.playerFirstJoinDates.get(uuidStr).isBlank()) {
                if (!date.equals(data.playerFirstJoinDates.get(uuidStr))) {
                    data.playerFirstJoinDates.put(uuidStr, date);
                    changed = true;
                }
            }
            Set<String> joinSet = data.playerJoinDates.computeIfAbsent(uuidStr, k -> new LinkedHashSet<>());
            if (joinSet.add(date)) {
                changed = true;
            }
        }
        if (changed) {
            save();
        }
    }

    public synchronized String getPlayerFirstJoinDate(UUID uuid) {
        ensureLoaded();
        if (uuid == null) {
            return "";
        }
        String d = data.playerFirstJoinDates.get(uuid.toString());
        return d == null ? "" : d;
    }

    public synchronized Set<String> getPlayerJoinDates(UUID uuid) {
        ensureLoaded();
        if (uuid == null) {
            return Set.of();
        }
        Set<String> s = data.playerJoinDates.get(uuid.toString());
        return s != null ? new LinkedHashSet<>(s) : Set.of();
    }

    public synchronized boolean addTpExcludedEntry(String rawEntry) {
        ensureLoaded();
        if (rawEntry == null || rawEntry.isBlank()) {
            return false;
        }
        boolean added = data.tpExcludedEntries.add(rawEntry.trim().toLowerCase(Locale.ROOT));
        if (added) {
            save();
        }
        return added;
    }

    public synchronized boolean removeTpExcludedEntry(String rawEntry) {
        ensureLoaded();
        if (rawEntry == null || rawEntry.isBlank()) {
            return false;
        }
        boolean removed = data.tpExcludedEntries.remove(rawEntry.trim().toLowerCase(Locale.ROOT));
        if (removed) {
            save();
        }
        return removed;
    }

    public synchronized Set<String> getTpExcludedEntries() {
        ensureLoaded();
        return new LinkedHashSet<>(data.tpExcludedEntries);
    }

    public synchronized boolean isTpExcludedInStore(UUID uuid, String playerName) {
        ensureLoaded();
        if (data.tpExcludedEntries.isEmpty()) {
            return false;
        }
        if (uuid != null && data.tpExcludedEntries.contains(uuid.toString().toLowerCase(Locale.ROOT))) {
            return true;
        }
        return playerName != null && !playerName.isBlank()
                && data.tpExcludedEntries.contains(playerName.trim().toLowerCase(Locale.ROOT));
    }

    public synchronized SpawnPointSnapshot getInitialSpawn() {
        ensureLoaded();
        return data.initialSpawn.toSnapshot();
    }

    public synchronized void setInitialSpawn(String dimension, double x, double y, double z, float yRot, float xRot) {
        ensureLoaded();
        data.initialSpawn = SpawnPointData.of(dimension, x, y, z, yRot, xRot);
        save();
    }

    public synchronized void clearInitialSpawn() {
        ensureLoaded();
        data.initialSpawn = new SpawnPointData();
        save();
    }

    public synchronized SpawnPointSnapshot getDefaultRespawn() {
        ensureLoaded();
        return data.defaultRespawn.toSnapshot();
    }

    public synchronized void setDefaultRespawn(String dimension, double x, double y, double z, float yRot, float xRot) {
        ensureLoaded();
        data.defaultRespawn = SpawnPointData.of(dimension, x, y, z, yRot, xRot);
        save();
    }

    public synchronized void clearDefaultRespawn() {
        ensureLoaded();
        data.defaultRespawn = new SpawnPointData();
        save();
    }

    public synchronized EventStatus getEventStatus() {
        ensureLoaded();
        if (data.eventStatus == null || data.eventStatus.isBlank()) {
            return EventStatus.RUNNING;
        }
        try {
            return EventStatus.valueOf(data.eventStatus.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return EventStatus.RUNNING;
        }
    }

    public synchronized long getEventStartedAtEpochMs() {
        ensureLoaded();
        return data.eventStartedAtEpochMs;
    }

    public synchronized void setEventStatus(EventStatus status, long startedAtEpochMs) {
        ensureLoaded();
        data.eventStatus = (status == null ? EventStatus.IDLE : status).name();
        data.eventStartedAtEpochMs = Math.max(0L, startedAtEpochMs);
        save();
    }

    public synchronized int getDayCount() {
        ensureLoaded();
        return Math.clamp(data.dayCount, 1, 3);
    }

    public synchronized void setDayCount(int day) {
        ensureLoaded();
        data.dayCount = Math.clamp(day, 1, 3);
        save();
    }

    public synchronized void saveBossEventStart(
            EventStatus prevStatus,
            long prevStartedMs,
            BlockPos worldSpawn,
            float worldSpawnAngle,
            Map<String, SavedPlayerState> participants
    ) {
        ensureLoaded();
        BossEventData b = data.bossEvent;
        b.active = true;
        b.previousEventStatus = (prevStatus == null ? EventStatus.IDLE : prevStatus).name();
        b.previousStartedAtEpochMs = Math.max(0L, prevStartedMs);
        b.hasSavedWorldSpawn = worldSpawn != null;
        if (worldSpawn != null) {
            b.worldSpawnX = worldSpawn.getX();
            b.worldSpawnY = worldSpawn.getY();
            b.worldSpawnZ = worldSpawn.getZ();
            b.worldSpawnAngle = worldSpawnAngle;
        }
        b.savedParticipants = participants != null ? new LinkedHashMap<>(participants) : new LinkedHashMap<>();
        b.lastBossParticipantUuids = new LinkedHashSet<>(b.savedParticipants.keySet());
        b.lateJoinSpectators.clear();
        b.teaserActive = false;
        b.teaserTargetEpochMs = 0L;
        b.teaserDurationMs = 0L;
        b.preTpReminderSent = false;
        save();
    }

    public synchronized void startBossTeaser(String presetId, long targetEpochMs, long durationMs) {
        ensureLoaded();
        BossEventData b = data.bossEvent;
        b.teaserActive = true;
        b.teaserPresetId = (presetId == null || presetId.isBlank()) ? "default" : presetId.trim().toLowerCase(Locale.ROOT);
        b.teaserTargetEpochMs = targetEpochMs;
        b.teaserDurationMs = Math.max(0L, durationMs);
        b.preTpReminderSent = false;
        save();
    }

    public synchronized void markBossTeaserReminderSent() {
        ensureLoaded();
        if (!data.bossEvent.preTpReminderSent) {
            data.bossEvent.preTpReminderSent = true;
            save();
        }
    }

    public synchronized void clearBossTeaser() {
        ensureLoaded();
        BossEventData b = data.bossEvent;
        if (b.teaserActive || b.teaserTargetEpochMs != 0L) {
            b.teaserActive = false;
            b.teaserTargetEpochMs = 0L;
            b.teaserDurationMs = 0L;
            b.preTpReminderSent = false;
            save();
        }
    }

    public synchronized BossTeaserSnapshot getBossTeaserState() {
        ensureLoaded();
        BossEventData b = data.bossEvent;
        return new BossTeaserSnapshot(
                b.teaserActive,
                b.teaserPresetId == null || b.teaserPresetId.isBlank() ? "default" : b.teaserPresetId,
                b.teaserTargetEpochMs,
                b.teaserDurationMs,
                b.preTpReminderSent
        );
    }

    public synchronized Set<String> getLastOrCurrentBossParticipantUuids() {
        ensureLoaded();
        if (!data.bossEvent.savedParticipants.isEmpty()) {
            LinkedHashSet<String> active = new LinkedHashSet<>(data.bossEvent.savedParticipants.keySet());
            active.removeAll(data.bossEvent.lateJoinSpectators);
            return active;
        }
        return new LinkedHashSet<>(data.bossEvent.lastBossParticipantUuids);
    }

    public synchronized void addLateJoinSpectator(UUID uuid) {
        ensureLoaded();
        if (uuid != null && data.bossEvent.lateJoinSpectators.add(uuid.toString())) {
            save();
        }
    }

    public synchronized void removeLateJoinSpectator(UUID uuid) {
        ensureLoaded();
        if (uuid != null && data.bossEvent.lateJoinSpectators.remove(uuid.toString())) {
            save();
        }
    }

    public synchronized boolean isLateJoinSpectator(UUID uuid) {
        ensureLoaded();
        return uuid != null && data.bossEvent.lateJoinSpectators.contains(uuid.toString());
    }

    public synchronized Set<String> getLateJoinSpectators() {
        ensureLoaded();
        return new LinkedHashSet<>(data.bossEvent.lateJoinSpectators);
    }

    public synchronized boolean isSavedBossParticipant(UUID uuid) {
        ensureLoaded();
        return uuid != null && data.bossEvent.savedParticipants.containsKey(uuid.toString());
    }

    public synchronized Map<String, SavedPlayerState> getSavedBossParticipants() {
        ensureLoaded();
        return new LinkedHashMap<>(data.bossEvent.savedParticipants);
    }

    public synchronized SavedWorldSpawn getSavedWorldSpawn() {
        ensureLoaded();
        BossEventData b = data.bossEvent;
        return new SavedWorldSpawn(b.hasSavedWorldSpawn, b.worldSpawnX, b.worldSpawnY, b.worldSpawnZ, b.worldSpawnAngle);
    }

    public synchronized EventStatus getBossPreviousEventStatus() {
        ensureLoaded();
        try {
            return EventStatus.valueOf(data.bossEvent.previousEventStatus.trim().toUpperCase());
        } catch (Exception e) {
            return EventStatus.IDLE;
        }
    }

    public synchronized long getBossPreviousStartedAtEpochMs() {
        ensureLoaded();
        return data.bossEvent.previousStartedAtEpochMs;
    }

    public synchronized void saveBossEnvironment(long dayTime, boolean raining, boolean thundering) {
        ensureLoaded();
        BossEventData b = data.bossEvent;
        b.hasSavedEnvironment = true;
        b.savedDayTime = dayTime;
        b.savedRaining = raining;
        b.savedThundering = thundering;
        save();
    }

    public synchronized SavedEnvironment getSavedBossEnvironment() {
        ensureLoaded();
        BossEventData b = data.bossEvent;
        return new SavedEnvironment(b.hasSavedEnvironment, b.savedDayTime, b.savedRaining, b.savedThundering);
    }

    public synchronized void finishBossEvent(Map<String, SavedPlayerState> offlinePendingRestores) {
        ensureLoaded();
        BossEventData b = data.bossEvent;
        b.active = false;
        b.hasSavedWorldSpawn = false;
        b.hasSavedEnvironment = false;
        b.savedParticipants.clear();
        b.lateJoinSpectators.clear();
        b.savedDoorBlocks.clear();
        if (offlinePendingRestores != null && !offlinePendingRestores.isEmpty()) {
            b.pendingRestores.putAll(offlinePendingRestores);
        }
        save();
    }

    // === 今回ゲームの参加者トラッキング ===

    public synchronized boolean hasParticipatedInCurrentGame(UUID uuid) {
        ensureLoaded();
        return uuid != null && data.gameParticipantUuids.contains(uuid.toString());
    }

    public synchronized void markGameParticipant(UUID uuid) {
        ensureLoaded();
        if (uuid != null && data.gameParticipantUuids.add(uuid.toString())) {
            save();
        }
    }

    public synchronized void markGameParticipants(Collection<UUID> uuids) {
        ensureLoaded();
        if (uuids == null || uuids.isEmpty()) {
            return;
        }
        boolean changed = false;
        for (UUID uuid : uuids) {
            if (uuid != null && data.gameParticipantUuids.add(uuid.toString())) {
                changed = true;
            }
        }
        if (changed) {
            save();
        }
    }

    public synchronized void clearGameParticipants() {
        ensureLoaded();
        if (!data.gameParticipantUuids.isEmpty()) {
            data.gameParticipantUuids.clear();
            save();
        }
    }

    // === IME 個人設定 ===

    public synchronized boolean isImeEnabledFor(UUID uuid) {
        ensureLoaded();
        return uuid == null || !data.imeDisabledPlayers.contains(uuid.toString());
    }

    public synchronized void setImeEnabledFor(UUID uuid, boolean enabled) {
        ensureLoaded();
        if (uuid == null) {
            return;
        }
        boolean changed = enabled
                ? data.imeDisabledPlayers.remove(uuid.toString())
                : data.imeDisabledPlayers.add(uuid.toString());
        if (changed) {
            save();
        }
    }

    public synchronized boolean isImeKanjiEnabledFor(UUID uuid) {
        ensureLoaded();
        return uuid == null || !data.imeKanjiDisabledPlayers.contains(uuid.toString());
    }

    public synchronized void setImeKanjiEnabledFor(UUID uuid, boolean enabled) {
        ensureLoaded();
        if (uuid == null) {
            return;
        }
        boolean changed = enabled
                ? data.imeKanjiDisabledPlayers.remove(uuid.toString())
                : data.imeKanjiDisabledPlayers.add(uuid.toString());
        if (changed) {
            save();
        }
    }

    // === Sit 個人設定 ===

    public synchronized boolean isSitEnabledFor(UUID uuid) {
        ensureLoaded();
        return uuid == null || !data.sitDisabledPlayers.contains(uuid.toString());
    }

    public synchronized void setSitEnabledFor(UUID uuid, boolean enabled) {
        ensureLoaded();
        if (uuid == null) {
            return;
        }
        boolean changed = enabled
                ? data.sitDisabledPlayers.remove(uuid.toString())
                : data.sitDisabledPlayers.add(uuid.toString());
        if (changed) {
            save();
        }
    }

    // === 共有拠点 (/home) ===

    public synchronized Map<String, HomeEntry> getHomes() {
        ensureLoaded();
        return new LinkedHashMap<>(data.homes);
    }

    public synchronized HomeEntry getHome(String normalizedKey) {
        ensureLoaded();
        if (normalizedKey == null || normalizedKey.isBlank()) {
            return null;
        }
        return data.homes.get(normalizedKey.trim().toLowerCase(Locale.ROOT));
    }

    public synchronized void putHome(String normalizedKey, HomeEntry entry) {
        ensureLoaded();
        if (normalizedKey == null || normalizedKey.isBlank() || entry == null) {
            return;
        }
        data.homes.put(normalizedKey.trim().toLowerCase(Locale.ROOT), entry);
        save();
    }

    public synchronized HomeEntry removeHome(String normalizedKey) {
        ensureLoaded();
        if (normalizedKey == null || normalizedKey.isBlank()) {
            return null;
        }
        String key = normalizedKey.trim().toLowerCase(Locale.ROOT);
        HomeEntry removed = data.homes.remove(key);
        if (removed != null) {
            if (key.equals(data.mainHomeKey)) {
                data.mainHomeKey = "";
            }
            save();
        }
        return removed;
    }

    public synchronized String getMainHomeKey() {
        ensureLoaded();
        return data.mainHomeKey == null ? "" : data.mainHomeKey;
    }

    public synchronized void setMainHomeKey(String normalizedKey) {
        ensureLoaded();
        data.mainHomeKey = normalizedKey == null ? "" : normalizedKey.trim().toLowerCase(Locale.ROOT);
        save();
    }

    public synchronized HomeEntry getMainHomeEntry() {
        ensureLoaded();
        if (data.mainHomeKey == null || data.mainHomeKey.isBlank()) {
            return null;
        }
        return data.homes.get(data.mainHomeKey);
    }

    public synchronized void addPendingFirstJoinStart(UUID uuid) {
        ensureLoaded();
        if (uuid != null && data.pendingFirstJoinStartUuids.add(uuid.toString())) {
            save();
        }
    }

    public synchronized void removePendingFirstJoinStart(UUID uuid) {
        ensureLoaded();
        if (uuid != null && data.pendingFirstJoinStartUuids.remove(uuid.toString())) {
            save();
        }
    }

    public synchronized boolean isPendingFirstJoinStart(UUID uuid) {
        ensureLoaded();
        return uuid != null && data.pendingFirstJoinStartUuids.contains(uuid.toString());
    }

    public synchronized Set<String> getPendingFirstJoinStartUuids() {
        ensureLoaded();
        return new LinkedHashSet<>(data.pendingFirstJoinStartUuids);
    }

    public synchronized void clearPendingFirstJoinStartUuids() {
        ensureLoaded();
        if (!data.pendingFirstJoinStartUuids.isEmpty()) {
            data.pendingFirstJoinStartUuids.clear();
            save();
        }
    }

    // === ボスイベント プリセット & 扉ブロック復元 ===

    public synchronized String getActiveBossPresetId() {
        ensureLoaded();
        ensureDefaultBossPresetLocked();
        return data.activeBossPresetId;
    }

    public synchronized BossEventPreset getActiveBossPreset() {
        ensureLoaded();
        ensureDefaultBossPresetLocked();
        BossEventPreset preset = data.bossPresets.get(data.activeBossPresetId);
        if (preset == null) {
            preset = BossEventPreset.createDefault("default");
            data.bossPresets.put("default", preset);
            data.activeBossPresetId = "default";
        }
        return preset.copy();
    }

    public synchronized Map<String, BossEventPreset> getBossPresets() {
        ensureLoaded();
        ensureDefaultBossPresetLocked();
        Map<String, BossEventPreset> copy = new LinkedHashMap<>();
        for (Map.Entry<String, BossEventPreset> entry : data.bossPresets.entrySet()) {
            copy.put(entry.getKey(), entry.getValue().copy());
        }
        return copy;
    }

    public synchronized BossEventPreset getBossPreset(String id) {
        ensureLoaded();
        ensureDefaultBossPresetLocked();
        if (id == null) {
            return null;
        }
        BossEventPreset p = data.bossPresets.get(id.trim().toLowerCase(Locale.ROOT));
        return p != null ? p.copy() : null;
    }

    public synchronized boolean selectBossPreset(String id) {
        ensureLoaded();
        ensureDefaultBossPresetLocked();
        if (id == null) {
            return false;
        }
        String key = id.trim().toLowerCase(Locale.ROOT);
        if (!data.bossPresets.containsKey(key)) {
            return false;
        }
        data.activeBossPresetId = key;
        save();
        return true;
    }

    public synchronized void saveBossPreset(BossEventPreset preset) {
        ensureLoaded();
        ensureDefaultBossPresetLocked();
        if (preset == null || preset.id == null || preset.id.isBlank()) {
            return;
        }
        String key = preset.id.trim().toLowerCase(Locale.ROOT);
        BossEventPreset copy = preset.copy();
        copy.normalize(key);
        data.bossPresets.put(key, copy);
        save();
    }

    public synchronized boolean createBossPreset(String id, String copyFromId) {
        ensureLoaded();
        ensureDefaultBossPresetLocked();
        if (id == null || id.isBlank()) {
            return false;
        }
        String key = id.trim().toLowerCase(Locale.ROOT);
        if (data.bossPresets.containsKey(key)) {
            return false;
        }
        BossEventPreset base = copyFromId != null ? data.bossPresets.get(copyFromId.trim().toLowerCase(Locale.ROOT)) : null;
        BossEventPreset created = base != null ? base.copyAs(key) : BossEventPreset.createDefault(key);
        data.bossPresets.put(key, created);
        data.activeBossPresetId = key;
        save();
        return true;
    }

    public synchronized boolean deleteBossPreset(String id) {
        ensureLoaded();
        ensureDefaultBossPresetLocked();
        if (id == null || data.bossPresets.size() <= 1) {
            return false;
        }
        String key = id.trim().toLowerCase(Locale.ROOT);
        if (data.bossPresets.remove(key) == null) {
            return false;
        }
        if (key.equals(data.activeBossPresetId)) {
            data.activeBossPresetId = data.bossPresets.keySet().iterator().next();
        }
        save();
        return true;
    }

    public synchronized BossEventPreset resetBossPreset(String id) {
        ensureLoaded();
        ensureDefaultBossPresetLocked();
        String key = (id == null || id.isBlank()) ? data.activeBossPresetId : id.trim().toLowerCase(Locale.ROOT);
        BossEventPreset def = BossEventPreset.createDefault(key);
        data.bossPresets.put(key, def);
        save();
        return def.copy();
    }

    public synchronized void setBossActivePresetId(String id) {
        ensureLoaded();
        data.bossEvent.activePresetId = (id == null || id.isBlank()) ? "default" : id.trim().toLowerCase(Locale.ROOT);
        save();
    }

    public synchronized String getBossActivePresetId() {
        ensureLoaded();
        return data.bossEvent.activePresetId == null || data.bossEvent.activePresetId.isBlank()
                ? "default" : data.bossEvent.activePresetId;
    }

    public synchronized void setSavedDoorBlocks(List<SavedDoorBlock> blocks) {
        ensureLoaded();
        data.bossEvent.savedDoorBlocks = blocks != null ? new ArrayList<>(blocks) : new ArrayList<>();
        save();
    }

    public synchronized List<SavedDoorBlock> getSavedDoorBlocks() {
        ensureLoaded();
        return new ArrayList<>(data.bossEvent.savedDoorBlocks);
    }

    public synchronized void clearSavedDoorBlocks() {
        ensureLoaded();
        if (!data.bossEvent.savedDoorBlocks.isEmpty()) {
            data.bossEvent.savedDoorBlocks.clear();
            save();
        }
    }

    public synchronized SavedPlayerState consumePendingRestore(UUID uuid) {
        ensureLoaded();
        if (uuid == null || data.bossEvent.pendingRestores.isEmpty()) {
            return null;
        }
        SavedPlayerState removed = data.bossEvent.pendingRestores.remove(uuid.toString());
        if (removed != null) {
            save();
        }
        return removed;
    }

    // === ボス報酬 受け取りボックス（ボス戦ごとに作り直し・受取完了で再開封不可） ===

    public synchronized long resetAndCreateRewardSession() {
        ensureLoaded();
        data.bossRewardSessionId = Math.max(1L, data.bossRewardSessionId + 1L);
        data.playerRewardBoxes.clear();
        save();
        return data.bossRewardSessionId;
    }

    public synchronized long getBossRewardSessionId() {
        ensureLoaded();
        return data.bossRewardSessionId;
    }

    public synchronized void storePlayerRewardOverflow(UUID uuid, String playerName, List<String> itemSnbtList) {
        ensureLoaded();
        if (uuid == null || itemSnbtList == null || itemSnbtList.isEmpty()) {
            return;
        }
        String key = uuid.toString();
        PlayerRewardBox box = data.playerRewardBoxes.get(key);
        if (box == null || box.sessionId != data.bossRewardSessionId) {
            box = new PlayerRewardBox();
            box.sessionId = data.bossRewardSessionId;
            box.playerName = playerName == null ? "" : playerName;
            box.claimed = false;
            box.itemSnbtList = new ArrayList<>();
            data.playerRewardBoxes.put(key, box);
        }
        if (playerName != null && !playerName.isBlank()) {
            box.playerName = playerName;
        }
        box.claimed = false;
        box.itemSnbtList.addAll(itemSnbtList);
        save();
    }

    public synchronized PlayerRewardBox getPlayerRewardBox(UUID uuid) {
        ensureLoaded();
        if (uuid == null) {
            return null;
        }
        PlayerRewardBox box = data.playerRewardBoxes.get(uuid.toString());
        if (box == null || box.sessionId != data.bossRewardSessionId) {
            return null;
        }
        return box.copy();
    }

    public synchronized void updatePlayerRewardBoxItems(UUID uuid, List<String> remainingSnbtList) {
        ensureLoaded();
        if (uuid == null) {
            return;
        }
        PlayerRewardBox box = data.playerRewardBoxes.get(uuid.toString());
        if (box == null) {
            return;
        }
        if (remainingSnbtList == null || remainingSnbtList.isEmpty()) {
            box.itemSnbtList.clear();
            box.claimed = true;
        } else {
            box.itemSnbtList = new ArrayList<>(remainingSnbtList);
            box.claimed = false;
        }
        save();
    }

    public record SavedWorldSpawn(boolean valid, int x, int y, int z, float angle) {
    }

    public record SavedEnvironment(boolean valid, long dayTime, boolean raining, boolean thundering) {
    }

    public record BossTeaserSnapshot(
            boolean active,
            String presetId,
            long targetEpochMs,
            long durationMs,
            boolean preTpReminderSent
    ) {
    }

    public record SpawnPointSnapshot(
            boolean enabled,
            String dimension,
            double x,
            double y,
            double z,
            float yRot,
            float xRot
    ) {
    }

    public static final class SpawnPointData {
        public boolean enabled = false;
        public String dimension = "minecraft:overworld";
        public double x;
        public double y;
        public double z;
        public float yRot;
        public float xRot;

        public static SpawnPointData of(String dimension, double x, double y, double z, float yRot, float xRot) {
            SpawnPointData s = new SpawnPointData();
            s.enabled = true;
            s.dimension = (dimension == null || dimension.isBlank()) ? "minecraft:overworld" : dimension.trim();
            s.x = x;
            s.y = y;
            s.z = z;
            s.yRot = yRot;
            s.xRot = xRot;
            return s;
        }

        public SpawnPointSnapshot toSnapshot() {
            return new SpawnPointSnapshot(
                    enabled,
                    dimension == null || dimension.isBlank() ? "minecraft:overworld" : dimension,
                    x, y, z, yRot, xRot
            );
        }
    }

    public static final class PlayerRewardBox {
        public long sessionId;
        public String playerName = "";
        public boolean claimed = false;
        public List<String> itemSnbtList = new ArrayList<>();

        public PlayerRewardBox copy() {
            PlayerRewardBox c = new PlayerRewardBox();
            c.sessionId = this.sessionId;
            c.playerName = this.playerName == null ? "" : this.playerName;
            c.claimed = this.claimed;
            c.itemSnbtList = this.itemSnbtList != null ? new ArrayList<>(this.itemSnbtList) : new ArrayList<>();
            return c;
        }
    }

    public static final class PrivateChestEntry {
        public String dimension = "minecraft:overworld";
        public int x;
        public int y;
        public int z;
        public String ownerUuid = "";
        public String ownerName = "";
        public long createdAtEpochMs;
    }

    public static String privateChestKey(String dimension, BlockPos pos) {
        return (dimension == null ? "minecraft:overworld" : dimension) + "|" + pos.getX() + "|" + pos.getY() + "|" + pos.getZ();
    }

    public synchronized PrivateChestEntry getPrivateChest(String dimension, BlockPos pos) {
        ensureLoaded();
        if (pos == null) {
            return null;
        }
        return data.privateChests.get(privateChestKey(dimension, pos));
    }

    public synchronized void putPrivateChest(PrivateChestEntry entry) {
        ensureLoaded();
        if (entry == null) {
            return;
        }
        String key = privateChestKey(entry.dimension, new BlockPos(entry.x, entry.y, entry.z));
        data.privateChests.put(key, entry);
        save();
    }

    public synchronized PrivateChestEntry removePrivateChest(String dimension, BlockPos pos) {
        ensureLoaded();
        if (pos == null) {
            return null;
        }
        PrivateChestEntry removed = data.privateChests.remove(privateChestKey(dimension, pos));
        if (removed != null) {
            save();
        }
        return removed;
    }

    public synchronized int countPrivateChestsByOwner(UUID ownerUuid) {
        ensureLoaded();
        if (ownerUuid == null) {
            return 0;
        }
        String target = ownerUuid.toString();
        int count = 0;
        for (PrivateChestEntry e : data.privateChests.values()) {
            if (e != null && target.equals(e.ownerUuid)) {
                count++;
            }
        }
        return count;
    }

    public synchronized List<PrivateChestEntry> getPrivateChestsByOwner(UUID ownerUuid) {
        ensureLoaded();
        List<PrivateChestEntry> list = new ArrayList<>();
        if (ownerUuid == null) {
            return list;
        }
        String target = ownerUuid.toString();
        for (PrivateChestEntry e : data.privateChests.values()) {
            if (e != null && target.equals(e.ownerUuid)) {
                list.add(e);
            }
        }
        return list;
    }

    public static final class SavedPlayerState {
        public String dimension = "minecraft:overworld";
        public double x;
        public double y;
        public double z;
        public float yRot;
        public float xRot;
        public String gameMode = "SURVIVAL";
        public boolean hasRespawn;
        public String respawnDimension = "minecraft:overworld";
        public int respawnX;
        public int respawnY;
        public int respawnZ;
        public float respawnAngle;
        public boolean respawnForced;
    }

    private static final class BossEventData {
        boolean active = false;
        String previousEventStatus = "RUNNING";
        long previousStartedAtEpochMs = 0L;
        boolean hasSavedWorldSpawn = false;
        int worldSpawnX;
        int worldSpawnY;
        int worldSpawnZ;
        float worldSpawnAngle;
        Map<String, SavedPlayerState> savedParticipants = new LinkedHashMap<>();
        Map<String, SavedPlayerState> pendingRestores = new LinkedHashMap<>();
        Set<String> lateJoinSpectators = new LinkedHashSet<>();
        Set<String> lastBossParticipantUuids = new LinkedHashSet<>();
        String activePresetId = "default";
        List<SavedDoorBlock> savedDoorBlocks = new ArrayList<>();
        boolean teaserActive = false;
        String teaserPresetId = "default";
        long teaserTargetEpochMs = 0L;
        long teaserDurationMs = 0L;
        boolean preTpReminderSent = false;
        boolean hasSavedEnvironment = false;
        long savedDayTime = 0L;
        boolean savedRaining = false;
        boolean savedThundering = false;
    }

    public static final class HomeEntry {
        public String name = "";
        public String ownerUuid = "";
        public String ownerName = "";
        public String dimension = "minecraft:overworld";
        public double x;
        public double y;
        public double z;
        public float yRot;
        public float xRot;
        public long createdAtEpochMs;
    }

    public static final class SavedDoorBlock {
        public String dimension = "minecraft:overworld";
        public int x;
        public int y;
        public int z;
        public String blockState = "minecraft:black_wool";

        public SavedDoorBlock() {
        }

        public SavedDoorBlock(String dimension, int x, int y, int z, String blockState) {
            this.dimension = dimension;
            this.x = x;
            this.y = y;
            this.z = z;
            this.blockState = blockState;
        }
    }

    public static final class BossEventPreset {
        public String id = "default";
        public String arenaDimension = "minecraft:overworld";
        public double arenaX = 144.5;
        public double arenaY = 9.0;
        public double arenaZ = 286.5;
        public float arenaYaw = 180.0f;
        public float arenaPitch = 0.0f;
        public boolean setWorldAndPlayerRespawn = true;

        public String doorDimension = "minecraft:overworld";
        public boolean doorHasPos1 = true;
        public int doorPos1X = 143;
        public int doorPos1Y = 8;
        public int doorPos1Z = 277;
        public boolean doorHasPos2 = true;
        public int doorPos2X = 145;
        public int doorPos2Y = 10;
        public int doorPos2Z = 277;
        public String doorTargetBlock = "minecraft:black_wool";
        public boolean doorRestoreOnEnd = true;
        public boolean doorExplosionFx = true;
        public boolean doorLightningFx = true;

        public boolean teaserEnabled = true;
        public int teaserDelaySeconds = 300;
        public String teaserMessage = "&8&o…どこからか不気味な地鳴りが響いている。マイクラ交流会に異変が近づいているようだ…";
        public int preTpReminderSeconds = 60;
        public String preTpReminderMessage = "&4&o…空気が重く震えている。間もなく何かが起こる…！";
        public boolean showTeaserCountdown = false;

        public String warningMessage = "&4&l⚠ &8&o地下深くに潜む、歴代の戦士を次々と薙ぎ払ってきた存在が動き出した。 &7&oマイクラ交流会に何かが起ころうとしている... &4何かが目覚めたようだ…";
        public String bossNameTitle = "&4&l造られた戦士、フェラス";
        public String bossSubtitle = "&7&o— 強敵ボス戦イベント —";
        public int titleFadeInTicks = 10;
        public int titleStayTicks = 80;
        public int titleFadeOutTicks = 20;

        public String preparingStatusName = "&c緊急ボスイベント準備中";
        public String battleStatusName = "&4&l強敵ボス戦イベント";

        public String waitingBossBarText = "&4&l⚠ 現在、緊急ボスイベント中 ⚠";
        public String battleBossBarText = "&4&l⚠ 強敵ボス戦イベント ⚠ &7— &c造られた戦士、フェラス";
        public String bossBarColor = "RED";
        public String bossBarOverlay = "NOTCHED_10";
        public boolean darkenScreen = true;
        public boolean showBossBarToRecordingMode = true;

        public boolean darknessEffectEnabled = true;
        public int darknessEffectTicks = 40;

        public boolean lateJoinSpectatorEnabled = true;
        public String lateJoinSpectatorMessage = "&4[緊急ボスイベント] &f現在ボスイベント中のため、OP視点の観戦モード（スペクテイター）で参加しました。";

        public List<String> rewardItemSnbtList = new ArrayList<>();
        public String rewardDistributionMode = "ALL_PARTICIPANTS";
        public int rewardWinnerCount = 1;
        public boolean suppressArenaMobDrops = true;

        public long arenaTimeOfDay = -1L;
        public String arenaWeather = "KEEP";

        public static BossEventPreset createDefault(String id) {
            BossEventPreset p = new BossEventPreset();
            p.id = (id == null || id.isBlank()) ? "default" : id.trim().toLowerCase(Locale.ROOT);
            return p;
        }

        public BossEventPreset copy() {
            return copyAs(this.id);
        }

        public BossEventPreset copyAs(String newId) {
            BossEventPreset c = new BossEventPreset();
            c.id = (newId == null || newId.isBlank()) ? "default" : newId.trim().toLowerCase(Locale.ROOT);
            c.arenaDimension = this.arenaDimension;
            c.arenaX = this.arenaX;
            c.arenaY = this.arenaY;
            c.arenaZ = this.arenaZ;
            c.arenaYaw = this.arenaYaw;
            c.arenaPitch = this.arenaPitch;
            c.setWorldAndPlayerRespawn = this.setWorldAndPlayerRespawn;
            c.doorDimension = this.doorDimension;
            c.doorHasPos1 = this.doorHasPos1;
            c.doorPos1X = this.doorPos1X;
            c.doorPos1Y = this.doorPos1Y;
            c.doorPos1Z = this.doorPos1Z;
            c.doorHasPos2 = this.doorHasPos2;
            c.doorPos2X = this.doorPos2X;
            c.doorPos2Y = this.doorPos2Y;
            c.doorPos2Z = this.doorPos2Z;
            c.doorTargetBlock = this.doorTargetBlock;
            c.doorRestoreOnEnd = this.doorRestoreOnEnd;
            c.doorExplosionFx = this.doorExplosionFx;
            c.doorLightningFx = this.doorLightningFx;
            c.teaserEnabled = this.teaserEnabled;
            c.teaserDelaySeconds = this.teaserDelaySeconds;
            c.teaserMessage = this.teaserMessage;
            c.preTpReminderSeconds = this.preTpReminderSeconds;
            c.preTpReminderMessage = this.preTpReminderMessage;
            c.showTeaserCountdown = this.showTeaserCountdown;
            c.warningMessage = this.warningMessage;
            c.bossNameTitle = this.bossNameTitle;
            c.bossSubtitle = this.bossSubtitle;
            c.titleFadeInTicks = this.titleFadeInTicks;
            c.titleStayTicks = this.titleStayTicks;
            c.titleFadeOutTicks = this.titleFadeOutTicks;
            c.preparingStatusName = this.preparingStatusName;
            c.battleStatusName = this.battleStatusName;
            c.waitingBossBarText = this.waitingBossBarText;
            c.battleBossBarText = this.battleBossBarText;
            c.bossBarColor = this.bossBarColor;
            c.bossBarOverlay = this.bossBarOverlay;
            c.darkenScreen = this.darkenScreen;
            c.showBossBarToRecordingMode = this.showBossBarToRecordingMode;
            c.darknessEffectEnabled = this.darknessEffectEnabled;
            c.darknessEffectTicks = this.darknessEffectTicks;
            c.lateJoinSpectatorEnabled = this.lateJoinSpectatorEnabled;
            c.lateJoinSpectatorMessage = this.lateJoinSpectatorMessage;
            c.rewardItemSnbtList = this.rewardItemSnbtList != null ? new ArrayList<>(this.rewardItemSnbtList) : new ArrayList<>();
            c.rewardDistributionMode = this.rewardDistributionMode;
            c.rewardWinnerCount = this.rewardWinnerCount;
            c.suppressArenaMobDrops = this.suppressArenaMobDrops;
            c.arenaTimeOfDay = this.arenaTimeOfDay;
            c.arenaWeather = this.arenaWeather;
            c.normalize(c.id);
            return c;
        }

        public void normalize(String fallbackId) {
            BossEventPreset def = new BossEventPreset();
            if (this.id == null || this.id.isBlank()) this.id = fallbackId != null ? fallbackId : "default";
            if (this.arenaDimension == null || this.arenaDimension.isBlank()) this.arenaDimension = def.arenaDimension;
            if (this.doorDimension == null || this.doorDimension.isBlank()) this.doorDimension = def.doorDimension;
            if (this.doorTargetBlock == null || this.doorTargetBlock.isBlank()) this.doorTargetBlock = def.doorTargetBlock;
            if (this.teaserMessage == null) this.teaserMessage = def.teaserMessage;
            if (this.preTpReminderMessage == null) this.preTpReminderMessage = def.preTpReminderMessage;
            if (this.warningMessage == null) this.warningMessage = def.warningMessage;
            if (this.bossNameTitle == null) this.bossNameTitle = def.bossNameTitle;
            if (this.bossSubtitle == null) this.bossSubtitle = def.bossSubtitle;
            if (this.preparingStatusName == null) this.preparingStatusName = def.preparingStatusName;
            if (this.battleStatusName == null) this.battleStatusName = def.battleStatusName;
            if (this.waitingBossBarText == null) this.waitingBossBarText = def.waitingBossBarText;
            if (this.battleBossBarText == null) this.battleBossBarText = def.battleBossBarText;
            if (this.bossBarColor == null || this.bossBarColor.isBlank()) this.bossBarColor = def.bossBarColor;
            if (this.bossBarOverlay == null || this.bossBarOverlay.isBlank()) this.bossBarOverlay = def.bossBarOverlay;
            if (this.lateJoinSpectatorMessage == null) this.lateJoinSpectatorMessage = def.lateJoinSpectatorMessage;
            if (this.rewardItemSnbtList == null) this.rewardItemSnbtList = new ArrayList<>();
            if (this.rewardDistributionMode == null || this.rewardDistributionMode.isBlank()) {
                this.rewardDistributionMode = def.rewardDistributionMode;
            } else {
                String mode = this.rewardDistributionMode.trim().toUpperCase(Locale.ROOT);
                if (!mode.equals("ALL_PARTICIPANTS") && !mode.equals("LOTTERY_SET") && !mode.equals("LOTTERY_PER_ITEM")) {
                    mode = "ALL_PARTICIPANTS";
                }
                this.rewardDistributionMode = mode;
            }
            this.teaserDelaySeconds = Math.clamp(this.teaserDelaySeconds, 0, 7200);
            this.preTpReminderSeconds = Math.clamp(this.preTpReminderSeconds, 0, 7200);
            this.rewardWinnerCount = Math.clamp(this.rewardWinnerCount, 1, 200);
            if (this.arenaWeather == null || this.arenaWeather.isBlank()) {
                this.arenaWeather = "KEEP";
            } else {
                String w = this.arenaWeather.trim().toUpperCase(Locale.ROOT);
                if (!w.equals("KEEP") && !w.equals("CLEAR") && !w.equals("RAIN") && !w.equals("THUNDER")) {
                    w = "KEEP";
                }
                this.arenaWeather = w;
            }
            this.titleFadeInTicks = Math.max(0, this.titleFadeInTicks);
            this.titleStayTicks = Math.max(10, this.titleStayTicks);
            this.titleFadeOutTicks = Math.max(0, this.titleFadeOutTicks);
            this.darknessEffectTicks = Math.max(0, this.darknessEffectTicks);
        }

        public boolean isDoorComplete() {
            return doorHasPos1 && doorHasPos2 && doorDimension != null && !doorDimension.isBlank();
        }
    }

    public record TpAreaSnapshot(
            String dimension,
            boolean hasPos1, int pos1X, int pos1Y, int pos1Z,
            boolean hasPos2, int pos2X, int pos2Y, int pos2Z
    ) {
        public boolean isComplete() {
            return hasPos1 && hasPos2 && dimension != null && !dimension.isBlank();
        }

        public int minX() {
            return Math.min(pos1X, pos2X);
        }

        public int maxX() {
            return Math.max(pos1X, pos2X);
        }

        public int minY() {
            return Math.min(pos1Y, pos2Y);
        }

        public int maxY() {
            return Math.max(pos1Y, pos2Y);
        }

        public int minZ() {
            return Math.min(pos1Z, pos2Z);
        }

        public int maxZ() {
            return Math.max(pos1Z, pos2Z);
        }

        public long horizontalArea() {
            if (!isComplete()) {
                return 0L;
            }
            return (long) (maxX() - minX() + 1) * (long) (maxZ() - minZ() + 1);
        }
    }

    public synchronized boolean hasTpAreaData() {
        ensureLoaded();
        return data.tpArea != null && (data.tpArea.hasPos1 || data.tpArea.hasPos2);
    }

    public synchronized int getKnownPlayerCount() {
        ensureLoaded();
        return data.knownPlayerUuids != null ? data.knownPlayerUuids.size() : 0;
    }

    public record MergeResult(
            boolean success,
            boolean tpAreaImported,
            int knownPlayersAdded,
            int homesImported,
            int presetsImported,
            String message
    ) {
    }

    public synchronized MergeResult mergeFromFile(Path oldStateFile, boolean overwriteExisting) {
        ensureLoaded();
        if (oldStateFile == null || !Files.exists(oldStateFile)) {
            return new MergeResult(false, false, 0, 0, 0, "ファイルが見つかりません");
        }
        try {
            String json = Files.readString(oldStateFile, StandardCharsets.UTF_8);
            StateData old = GSON.fromJson(json, StateData.class);
            if (old == null) {
                return new MergeResult(false, false, 0, 0, 0, "JSONが空です");
            }
            normalizeDataLocked(old);

            if ((overwriteExisting || data.statusChannelId.isBlank()) && !old.statusChannelId.isBlank()) {
                data.statusChannelId = old.statusChannelId;
            }
            if ((overwriteExisting || data.statusMessageId.isBlank()) && !old.statusMessageId.isBlank()) {
                data.statusMessageId = old.statusMessageId;
            }

            boolean tpImported = false;
            if ((old.tpArea.hasPos1 || old.tpArea.hasPos2) && (overwriteExisting || !hasTpAreaData())) {
                data.tpArea = old.tpArea;
                tpImported = true;
            }

            int playersAdded = 0;
            for (String uuid : old.knownPlayerUuids) {
                if (data.knownPlayerUuids.add(uuid)) {
                    playersAdded++;
                }
            }
            for (Map.Entry<String, String> e : old.playerFirstJoinDates.entrySet()) {
                if (overwriteExisting || !data.playerFirstJoinDates.containsKey(e.getKey())) {
                    data.playerFirstJoinDates.put(e.getKey(), e.getValue());
                }
            }
            for (Map.Entry<String, Set<String>> e : old.playerJoinDates.entrySet()) {
                if (e.getValue() != null) {
                    data.playerJoinDates.computeIfAbsent(e.getKey(), k -> new LinkedHashSet<>()).addAll(e.getValue());
                }
            }
            data.tpExcludedEntries.addAll(old.tpExcludedEntries);

            if (old.initialSpawn.enabled && (overwriteExisting || !data.initialSpawn.enabled)) {
                data.initialSpawn = old.initialSpawn;
            }
            if (old.defaultRespawn.enabled && (overwriteExisting || !data.defaultRespawn.enabled)) {
                data.defaultRespawn = old.defaultRespawn;
            }

            int homesImported = 0;
            for (Map.Entry<String, HomeEntry> entry : old.homes.entrySet()) {
                if (overwriteExisting || !data.homes.containsKey(entry.getKey())) {
                    data.homes.put(entry.getKey(), entry.getValue());
                    homesImported++;
                }
            }
            if ((overwriteExisting || data.mainHomeKey.isBlank()) && !old.mainHomeKey.isBlank()) {
                data.mainHomeKey = old.mainHomeKey;
            }

            int presetsImported = 0;
            for (Map.Entry<String, BossEventPreset> entry : old.bossPresets.entrySet()) {
                if (overwriteExisting || !data.bossPresets.containsKey(entry.getKey())) {
                    entry.getValue().normalize(entry.getKey());
                    data.bossPresets.put(entry.getKey(), entry.getValue());
                    presetsImported++;
                }
            }

            if (overwriteExisting && old.dayCount >= 1 && old.dayCount <= 3) {
                data.dayCount = old.dayCount;
            }

            data.schemaVersion = CURRENT_SCHEMA_VERSION;
            save();
            return new MergeResult(true, tpImported, playersAdded, homesImported, presetsImported, "OK");
        } catch (Exception e) {
            return new MergeResult(false, false, 0, 0, 0, e.getMessage());
        }
    }

    private static final class StateData {
        int schemaVersion = 0;
        String statusChannelId = "";
        String statusMessageId = "";
        TpAreaData tpArea = new TpAreaData();
        Set<String> knownPlayerUuids = new HashSet<>();
        Map<String, String> playerFirstJoinDates = new LinkedHashMap<>();
        Map<String, Set<String>> playerJoinDates = new LinkedHashMap<>();
        Set<String> tpExcludedEntries = new LinkedHashSet<>();
        Set<String> gameParticipantUuids = new LinkedHashSet<>();
        Set<String> imeDisabledPlayers = new HashSet<>();
        Set<String> imeKanjiDisabledPlayers = new HashSet<>();
        Set<String> sitDisabledPlayers = new HashSet<>();
        Map<String, HomeEntry> homes = new LinkedHashMap<>();
        String mainHomeKey = "";
        Set<String> pendingFirstJoinStartUuids = new LinkedHashSet<>();
        String eventStatus = "RUNNING";
        long eventStartedAtEpochMs = 0L;
        int dayCount = 1;
        SpawnPointData initialSpawn = new SpawnPointData();
        SpawnPointData defaultRespawn = new SpawnPointData();
        BossEventData bossEvent = new BossEventData();
        String activeBossPresetId = "default";
        Map<String, BossEventPreset> bossPresets = new LinkedHashMap<>();
        long bossRewardSessionId = 0L;
        Map<String, PlayerRewardBox> playerRewardBoxes = new LinkedHashMap<>();
        Map<String, PrivateChestEntry> privateChests = new LinkedHashMap<>();
    }

    private static final class TpAreaData {
        String dimension = "";
        boolean hasPos1 = false;
        int pos1X;
        int pos1Y;
        int pos1Z;
        boolean hasPos2 = false;
        int pos2X;
        int pos2Y;
        int pos2Z;
    }
}
