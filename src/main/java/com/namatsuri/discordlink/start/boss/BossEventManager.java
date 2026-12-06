package com.namatsuri.discordlink.start.boss;

import com.namatsuri.discordlink.config.StateStore;
import com.namatsuri.discordlink.start.CheckpointManager;
import com.namatsuri.discordlink.start.EventStartManager;
import com.namatsuri.discordlink.start.PlayerJoinTracker;
import com.namatsuri.discordlink.start.PlayerModeManager;
import com.namatsuri.discordlink.util.TextFormatUtil;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * サーバー側のみで完結する緊急ボスイベント（匂わせ遅延TP・戦闘演出・Mobドロップ制御・報酬配布）マネージャー。
 */
public final class BossEventManager {
    private static final BossEventManager INSTANCE = new BossEventManager();
    private static final Random RANDOM = new Random();
    private static final double ARENA_DROP_SUPPRESS_RADIUS_SQ = 128.0 * 128.0;

    private ServerBossEvent emergencyBossBar;
    private ServerBossEvent teaserBossBar;
    private int tickCounter = 0;

    private BossEventManager() {
    }

    public static BossEventManager getInstance() {
        return INSTANCE;
    }

    public boolean isBossEventActive() {
        StateStore.EventStatus status = EventStartManager.getInstance().getEventStatus();
        return status == StateStore.EventStatus.BOSS_PREPARING || status == StateStore.EventStatus.BOSS_BATTLE;
    }

    public boolean isTeaserCountdownActive() {
        return StateStore.getInstance().getBossTeaserState().active();
    }

    public void onServerStarted(MinecraftServer server) {
        tickCounter = 0;
        if (isBossEventActive()) {
            syncBossBarForAll(server);
        } else if (isTeaserCountdownActive()) {
            syncTeaserBossBar(server);
        }
    }

    public void onServerStopping(MinecraftServer server) {
        clearBossBar();
        clearTeaserBossBar();
    }

    public void onServerTick(MinecraftServer server) {
        if (server == null) {
            return;
        }
        tickCounter++;
        if (tickCounter < 20) {
            return;
        }
        tickCounter = 0;

        if (isBossEventActive()) {
            clearTeaserBossBar();
            syncBossBarForAll(server);
            ensureSpectatorCameras(server);
            return;
        }

        StateStore store = StateStore.getInstance();
        StateStore.BossTeaserSnapshot teaser = store.getBossTeaserState();
        if (!teaser.active()) {
            clearTeaserBossBar();
            return;
        }

        StateStore.BossEventPreset preset = store.getBossPreset(teaser.presetId());
        if (preset == null) {
            preset = store.getActiveBossPreset();
        }
        long now = System.currentTimeMillis();
        long remainMs = teaser.targetEpochMs() - now;

        if (remainMs <= 0L) {
            clearTeaserBossBar();
            store.clearBossTeaser();
            prepareBossEventImmediate(server, server.createCommandSourceStack());
            return;
        }

        if (!teaser.preTpReminderSent()
                && preset.preTpReminderSeconds > 0
                && remainMs <= preset.preTpReminderSeconds * 1000L) {
            store.markBossTeaserReminderSent();
            if (preset.preTpReminderMessage != null && !preset.preTpReminderMessage.isBlank()) {
                server.getPlayerList().broadcastSystemMessage(TextFormatUtil.parse(preset.preTpReminderMessage), false);
                for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                    p.playNotifySound(SoundEvents.WARDEN_HEARTBEAT, SoundSource.MASTER, 0.7f, 0.75f);
                }
            }
        }

        syncTeaserBossBar(server);
    }

    public boolean prepareBossEvent(MinecraftServer server, CommandSourceStack source) {
        return triggerBossEvent(server, source, null);
    }

    /**
     * ボスイベントを発火する。匂わせ設定が有効（または秒数指定あり）の場合は匂わせ文を送信し、指定秒数後にアリーナTPを実行する。
     */
    public boolean triggerBossEvent(MinecraftServer server, CommandSourceStack source, Integer overrideDelaySeconds) {
        if (isBossEventActive()) {
            source.sendFailure(TextFormatUtil.parse("&c[Event] すでに緊急ボスイベントが進行中です。"));
            return false;
        }
        StateStore store = StateStore.getInstance();
        StateStore.BossEventPreset preset = store.getActiveBossPreset();

        ResourceLocation arenaDimId = ResourceLocation.tryParse(preset.arenaDimension);
        ResourceKey<Level> arenaDimKey = arenaDimId != null ? ResourceKey.create(Registries.DIMENSION, arenaDimId) : Level.OVERWORLD;
        if (server.getLevel(arenaDimKey) == null) {
            source.sendFailure(TextFormatUtil.parse("&c[Event] アリーナのディメンションが見つかりません: " + preset.arenaDimension));
            return false;
        }

        int delaySec = overrideDelaySeconds != null
                ? Math.max(0, overrideDelaySeconds)
                : (preset.teaserEnabled ? Math.max(0, preset.teaserDelaySeconds) : 0);

        if (delaySec <= 0) {
            store.clearBossTeaser();
            clearTeaserBossBar();
            return prepareBossEventImmediate(server, source);
        }

        if (store.getBossTeaserState().active()) {
            source.sendFailure(TextFormatUtil.parse(
                    "&e[Event] すでに匂わせ待機タイマーが稼働中です。即時TPするには &6/event boss-event now&e、中止するには &6/event boss-event cancel &eを実行してください。"
            ));
            return false;
        }

        long durationMs = delaySec * 1000L;
        long targetMs = System.currentTimeMillis() + durationMs;
        store.startBossTeaser(preset.id, targetMs, durationMs);

        if (preset.teaserMessage != null && !preset.teaserMessage.isBlank()) {
            server.getPlayerList().broadcastSystemMessage(TextFormatUtil.parse(preset.teaserMessage), false);
        }
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            p.playNotifySound(SoundEvents.AMBIENT_CAVE.value(), SoundSource.MASTER, 0.9f, 0.7f);
        }
        syncTeaserBossBar(server);

        final int secFinal = delaySec;
        final String pid = preset.id;
        // 一般参加者にネタバレしないよう broadcastToAdmins=false で実行者のみに通知
        source.sendSuccess(() -> TextFormatUtil.parse(String.format(
                "&4[Event] &e匂わせチャットを送信しました [%s]！ &f%d秒後 (%d分%d秒後) に自動でボスアリーナへ全員TPします。&7(即時TP: /event boss-event now | 中止: /event boss-event cancel)",
                pid, secFinal, secFinal / 60, secFinal % 60
        )), false);
        return true;
    }

    public boolean cancelBossTeaser(MinecraftServer server, CommandSourceStack source) {
        StateStore store = StateStore.getInstance();
        if (!store.getBossTeaserState().active()) {
            source.sendFailure(TextFormatUtil.parse("&c[Event] 現在稼働中の匂わせ待機タイマーはありません。"));
            return false;
        }
        store.clearBossTeaser();
        clearTeaserBossBar();
        source.sendSuccess(() -> TextFormatUtil.parse("&6[Event] &eボスイベントの匂わせ待機タイマーをキャンセルしました。"), false);
        return true;
    }

    /**
     * 待機時間をスキップし、即座に警告文送信＆全員アリーナTPを実行する (/event boss-event now)。
     */
    public boolean prepareBossEventImmediate(MinecraftServer server, CommandSourceStack source) {
        if (isBossEventActive()) {
            source.sendFailure(TextFormatUtil.parse("&c[Event] すでに緊急ボスイベントが進行中です。"));
            return false;
        }
        StateStore store = StateStore.getInstance();
        StateStore.BossTeaserSnapshot teaser = store.getBossTeaserState();
        StateStore.BossEventPreset preset = teaser.active() && store.getBossPreset(teaser.presetId()) != null
                ? store.getBossPreset(teaser.presetId())
                : store.getActiveBossPreset();

        store.clearBossTeaser();
        clearTeaserBossBar();

        ResourceLocation arenaDimId = ResourceLocation.tryParse(preset.arenaDimension);
        ResourceKey<Level> arenaDimKey = arenaDimId != null ? ResourceKey.create(Registries.DIMENSION, arenaDimId) : Level.OVERWORLD;
        ServerLevel arenaLevel = server.getLevel(arenaDimKey);
        if (arenaLevel == null) {
            source.sendFailure(TextFormatUtil.parse("&c[Event] アリーナのディメンションが見つかりません: " + preset.arenaDimension));
            return false;
        }

        StateStore.EventStatus prevStatus = EventStartManager.getInstance().getEventStatus();
        long prevStartedMs = store.getEventStartedAtEpochMs();

        Map<String, StateStore.SavedPlayerState> participants = new LinkedHashMap<>();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            participants.put(player.getUUID().toString(), capturePlayerState(player));
        }

        ServerLevel overworld = server.getLevel(Level.OVERWORLD);
        BlockPos oldWorldSpawn = overworld != null ? overworld.getSharedSpawnPos() : BlockPos.ZERO;
        float oldWorldAngle = overworld != null ? overworld.getSharedSpawnAngle() : 0.0f;
        store.saveBossEventStart(prevStatus, prevStartedMs, oldWorldSpawn, oldWorldAngle, participants);
        store.setBossActivePresetId(preset.id);
        if (overworld != null) {
            store.saveBossEnvironment(overworld.getDayTime(), overworld.isRaining(), overworld.isThundering());
            applyBossEnvironment(overworld, preset);
        }
        EventStartManager.getInstance().setStatusDirect(StateStore.EventStatus.BOSS_PREPARING, server, prevStartedMs);

        // ① 警告メッセージ送信
        if (preset.warningMessage != null && !preset.warningMessage.isBlank()) {
            server.getPlayerList().broadcastSystemMessage(TextFormatUtil.parse(preset.warningMessage), false);
        }

        // ② 全員をプリセットのアリーナ座標へTP & リスポーン/ワールドスポーン設定
        BlockPos arenaBlockPos = BlockPos.containing(preset.arenaX, preset.arenaY, preset.arenaZ);
        if (preset.setWorldAndPlayerRespawn && overworld != null && arenaDimKey.equals(Level.OVERWORLD)) {
            overworld.setDefaultSpawnPos(arenaBlockPos, preset.arenaYaw);
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            player.resetFallDistance();
            player.setDeltaMovement(0, 0, 0);
            player.teleportTo(arenaLevel, preset.arenaX, preset.arenaY, preset.arenaZ, preset.arenaYaw, preset.arenaPitch);
            if (preset.setWorldAndPlayerRespawn) {
                player.setRespawnPosition(arenaDimKey, arenaBlockPos, preset.arenaYaw, true, false);
            }
            player.playNotifySound(SoundEvents.WARDEN_HEARTBEAT, SoundSource.MASTER, 1.0f, 0.8f);
        }

        syncBossBarForAll(server);
        final String pid = preset.id;
        final int pSize = participants.size();
        source.sendSuccess(() -> TextFormatUtil.parse("&4[Event] &c緊急ボスイベント準備（アリーナTP）を実行しました [" + pid + "]（" + pSize + "人の座標を記録）。"), true);
        return true;
    }

    public boolean startBossBattle(MinecraftServer server, CommandSourceStack source) {
        if (!isBossEventActive()) {
            source.sendFailure(TextFormatUtil.parse("&c[Event] 先に /event boss-event (または /event boss-event now) を実行してください。"));
            return false;
        }
        StateStore store = StateStore.getInstance();
        StateStore.BossEventPreset preset = store.getBossPreset(store.getBossActivePresetId());
        if (preset == null) {
            preset = store.getActiveBossPreset();
        }

        int removedCount = 0;
        if (preset.isDoorComplete()) {
            ResourceLocation doorDimId = ResourceLocation.tryParse(preset.doorDimension);
            ResourceKey<Level> doorDimKey = doorDimId != null ? ResourceKey.create(Registries.DIMENSION, doorDimId) : Level.OVERWORLD;
            ServerLevel doorLevel = server.getLevel(doorDimKey);
            if (doorLevel != null) {
                int minX = Math.min(preset.doorPos1X, preset.doorPos2X);
                int maxX = Math.max(preset.doorPos1X, preset.doorPos2X);
                int minY = Math.min(preset.doorPos1Y, preset.doorPos2Y);
                int maxY = Math.max(preset.doorPos1Y, preset.doorPos2Y);
                int minZ = Math.min(preset.doorPos1Z, preset.doorPos2Z);
                int maxZ = Math.max(preset.doorPos1Z, preset.doorPos2Z);

                boolean matchAll = "all".equalsIgnoreCase(preset.doorTargetBlock);
                Block targetBlock = null;
                if (!matchAll) {
                    ResourceLocation blockId = ResourceLocation.tryParse(preset.doorTargetBlock);
                    if (blockId != null) {
                        targetBlock = BuiltInRegistries.BLOCK.getOptional(blockId).orElse(null);
                    }
                }

                List<StateStore.SavedDoorBlock> savedBlocks = new ArrayList<>();
                for (int x = minX; x <= maxX; x++) {
                    for (int y = minY; y <= maxY; y++) {
                        for (int z = minZ; z <= maxZ; z++) {
                            BlockPos pos = new BlockPos(x, y, z);
                            BlockState state = doorLevel.getBlockState(pos);
                            boolean shouldBreak = matchAll ? !state.isAir() : (targetBlock != null && state.is(targetBlock));
                            if (shouldBreak) {
                                savedBlocks.add(new StateStore.SavedDoorBlock(
                                        preset.doorDimension, x, y, z, BlockStateParser.serialize(state)
                                ));
                                doorLevel.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
                                removedCount++;
                            }
                        }
                    }
                }
                if (!savedBlocks.isEmpty()) {
                    store.setSavedDoorBlocks(savedBlocks);
                }

                double cx = (minX + maxX + 1) / 2.0;
                double cy = (minY + maxY + 1) / 2.0;
                double cz = (minZ + maxZ + 1) / 2.0;
                if (preset.doorExplosionFx) {
                    doorLevel.sendParticles(ParticleTypes.EXPLOSION_EMITTER, cx, cy, cz, 2, 0.8, 0.8, 0.2, 0.0);
                    doorLevel.sendParticles(ParticleTypes.LARGE_SMOKE, cx, cy, cz, 18, 1.2, 1.0, 0.4, 0.05);
                    doorLevel.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, cx, cy, cz, 16, 1.2, 1.0, 0.4, 0.06);
                    doorLevel.playSound(null, cx, cy, cz, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 1.2f, 0.9f);
                }
                if (preset.doorLightningFx) {
                    LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(doorLevel);
                    if (bolt != null) {
                        bolt.moveTo(cx, cy, cz);
                        bolt.setVisualOnly(true);
                        doorLevel.addFreshEntity(bolt);
                    }
                }
            }
        }

        Component title = TextFormatUtil.parse(preset.bossNameTitle);
        Component subtitle = TextFormatUtil.parse(preset.bossSubtitle);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            player.connection.send(new ClientboundSetTitlesAnimationPacket(
                    preset.titleFadeInTicks, preset.titleStayTicks, preset.titleFadeOutTicks
            ));
            player.connection.send(new ClientboundSetTitleTextPacket(title));
            player.connection.send(new ClientboundSetSubtitleTextPacket(subtitle));
            player.playNotifySound(SoundEvents.WITHER_SPAWN, SoundSource.MASTER, 0.85f, 0.75f);
            if (preset.darknessEffectEnabled && preset.darknessEffectTicks > 0 && !store.isLateJoinSpectator(player.getUUID())) {
                player.addEffect(new MobEffectInstance(MobEffects.DARKNESS, preset.darknessEffectTicks, 0, false, false));
            }
        }

        long prevStartedMs = store.getBossPreviousStartedAtEpochMs();
        EventStartManager.getInstance().setStatusDirect(StateStore.EventStatus.BOSS_BATTLE, server, prevStartedMs);
        syncBossBarForAll(server);

        int finalRemoved = removedCount;
        source.sendSuccess(() -> TextFormatUtil.parse("&4[Event] &c強敵ボス戦イベントを開始しました！（扉ブロック削除: " + finalRemoved + "個）"), true);
        return true;
    }

    public boolean endBossEvent(MinecraftServer server, CommandSourceStack source) {
        if (!isBossEventActive()) {
            source.sendFailure(TextFormatUtil.parse("&c[Event] 現在ボスイベントは進行中ではありません。"));
            return false;
        }
        StateStore store = StateStore.getInstance();

        ServerLevel overworld = server.getLevel(Level.OVERWORLD);
        StateStore.SavedWorldSpawn savedWorldSpawn = store.getSavedWorldSpawn();
        if (overworld != null && savedWorldSpawn.valid()) {
            overworld.setDefaultSpawnPos(new BlockPos(savedWorldSpawn.x(), savedWorldSpawn.y(), savedWorldSpawn.z()), savedWorldSpawn.angle());
        }
        StateStore.SavedEnvironment savedEnv = store.getSavedBossEnvironment();
        if (overworld != null && savedEnv.valid()) {
            overworld.setDayTime(savedEnv.dayTime());
            if (savedEnv.thundering()) {
                overworld.setWeatherParameters(0, 6000, true, true);
            } else if (savedEnv.raining()) {
                overworld.setWeatherParameters(0, 6000, true, false);
            } else {
                overworld.setWeatherParameters(6000, 0, false, false);
            }
        }

        Map<String, StateStore.SavedPlayerState> offlinePending = new LinkedHashMap<>();
        int restoredCount = 0;
        for (Map.Entry<String, StateStore.SavedPlayerState> entry : store.getSavedBossParticipants().entrySet()) {
            UUID uuid = UUID.fromString(entry.getKey());
            ServerPlayer player = server.getPlayerList().getPlayer(uuid);
            if (player != null) {
                restorePlayerState(server, player, entry.getValue());
                restoredCount++;
            } else {
                offlinePending.put(entry.getKey(), entry.getValue());
            }
        }

        Set<String> lateJoiners = store.getLateJoinSpectators();
        StateStore.EventStatus prevStatus = store.getBossPreviousEventStatus();
        long prevStartedMs = store.getBossPreviousStartedAtEpochMs();

        int restoredDoorCount = 0;
        StateStore.BossEventPreset preset = store.getBossPreset(store.getBossActivePresetId());
        if (preset == null) {
            preset = store.getActiveBossPreset();
        }
        if (preset.doorRestoreOnEnd) {
            for (StateStore.SavedDoorBlock b : store.getSavedDoorBlocks()) {
                ResourceLocation dId = ResourceLocation.tryParse(b.dimension);
                ServerLevel dLevel = dId != null ? server.getLevel(ResourceKey.create(Registries.DIMENSION, dId)) : overworld;
                if (dLevel != null) {
                    try {
                        BlockState parsed = BlockStateParser.parseForBlock(dLevel.holderLookup(Registries.BLOCK), b.blockState, false).blockState();
                        dLevel.setBlock(new BlockPos(b.x, b.y, b.z), parsed, 3);
                        restoredDoorCount++;
                    } catch (Exception ignored) {
                    }
                }
            }
        }

        store.finishBossEvent(offlinePending);
        CheckpointManager.getInstance().clearPlayerProgress();
        clearBossBar();
        EventStartManager.getInstance().setStatusDirect(prevStatus, server, prevStartedMs);

        int lateJoinStarted = 0;
        for (String uuidStr : lateJoiners) {
            ServerPlayer latePlayer = server.getPlayerList().getPlayer(UUID.fromString(uuidStr));
            if (latePlayer != null) {
                latePlayer.setCamera(latePlayer);
                latePlayer.setGameMode(GameType.SURVIVAL);
                BossLeaveItem.removeLeaveItems(latePlayer);
                if (EventStartManager.getInstance().executeSinglePlayerStart(server, latePlayer)) {
                    lateJoinStarted++;
                }
            }
        }

        int finalRestored = restoredCount;
        int finalLate = lateJoinStarted;
        int finalDoor = restoredDoorCount;
        source.sendSuccess(
                () -> TextFormatUtil.parse(String.format(
                        "&6[Event] &aボスイベントを終了しました（座標復元: %d人, 扉復元: %d個, 途中参加者TP: %d人）。",
                        finalRestored, finalDoor, finalLate
                )),
                true
        );
        return true;
    }

    /**
     * ボス戦中、アリーナ周辺のMobドロップ品を抑制・無効化する。
     */
    public void onLivingDrops(LivingDropsEvent event) {
        if (EventStartManager.getInstance().getEventStatus() != StateStore.EventStatus.BOSS_BATTLE) {
            return;
        }
        Entity entity = event.getEntity();
        if (entity == null || entity instanceof Player || entity.level().isClientSide()) {
            return;
        }
        StateStore store = StateStore.getInstance();
        StateStore.BossEventPreset preset = store.getBossPreset(store.getBossActivePresetId());
        if (preset == null) {
            preset = store.getActiveBossPreset();
        }
        if (!preset.suppressArenaMobDrops) {
            return;
        }
        String dim = entity.level().dimension().location().toString();
        if (!dim.equals(preset.arenaDimension)) {
            return;
        }
        double dx = entity.getX() - preset.arenaX;
        double dz = entity.getZ() - preset.arenaZ;
        if (dx * dx + dz * dz <= ARENA_DROP_SUPPRESS_RADIUS_SQ) {
            event.getDrops().clear();
            event.setCanceled(true);
        }
    }

    /**
     * ボス報酬をプリセット設定に従って配布し、インベントリから溢れた分は専用受け取りボックス（1回限り）へ格納する。
     */
    public boolean distributeBossRewards(
            MinecraftServer server,
            String presetIdOrNull,
            Collection<ServerPlayer> explicitTargetsOrNull,
            CommandSourceStack source
    ) {
        if (server == null) {
            return false;
        }
        StateStore store = StateStore.getInstance();
        StateStore.BossEventPreset preset = (presetIdOrNull != null && !presetIdOrNull.isBlank())
                ? store.getBossPreset(presetIdOrNull)
                : store.getBossPreset(store.getBossActivePresetId());
        if (preset == null) {
            preset = store.getActiveBossPreset();
        }

        HolderLookup.Provider registries = server.registryAccess();
        List<ItemStack> rewardTemplates = BossRewardEditMenu.deserializeItems(registries, preset.rewardItemSnbtList);
        if (rewardTemplates.isEmpty()) {
            final String pid = preset.id;
            source.sendFailure(TextFormatUtil.parse(
                    "&c[BossReward] プリセット「" + pid + "」に報酬アイテムが登録されていません。/event boss-config から報酬アイテムを設定してください。"
            ));
            return false;
        }

        List<UUID> candidateUuids = new ArrayList<>();
        if (explicitTargetsOrNull != null && !explicitTargetsOrNull.isEmpty()) {
            for (ServerPlayer p : explicitTargetsOrNull) {
                if (p != null && !candidateUuids.contains(p.getUUID())) {
                    candidateUuids.add(p.getUUID());
                }
            }
        } else {
            Set<String> bossParticipants = store.getLastOrCurrentBossParticipantUuids();
            for (String uStr : bossParticipants) {
                try {
                    UUID u = UUID.fromString(uStr);
                    if (!candidateUuids.contains(u)) {
                        candidateUuids.add(u);
                    }
                } catch (IllegalArgumentException ignored) {
                }
            }
            if (candidateUuids.isEmpty()) {
                for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                    if (!store.isLateJoinSpectator(p.getUUID())
                            && p.gameMode.getGameModeForPlayer() != GameType.SPECTATOR) {
                        candidateUuids.add(p.getUUID());
                    }
                }
            }
            if (candidateUuids.isEmpty()) {
                for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                    candidateUuids.add(p.getUUID());
                }
            }
        }

        if (candidateUuids.isEmpty()) {
            source.sendFailure(TextFormatUtil.parse(
                    "&c[BossReward] 配布対象となるボス戦参加者が見つかりません（個別配布は /event boss-reward give-targets <targets> を使用してください）。"
            ));
            return false;
        }

        // 新しいボス報酬セッションを作成（前回の未受取ボックスは作り直し）
        store.resetAndCreateRewardSession();

        Map<UUID, List<ItemStack>> grants = new LinkedHashMap<>();
        String mode = explicitTargetsOrNull != null ? "ALL_PARTICIPANTS" : preset.rewardDistributionMode;

        switch (mode) {
            case "LOTTERY_SET" -> {
                List<UUID> shuffled = new ArrayList<>(candidateUuids);
                Collections.shuffle(shuffled, RANDOM);
                int winners = Math.min(Math.max(1, preset.rewardWinnerCount), shuffled.size());
                for (int i = 0; i < winners; i++) {
                    UUID winner = shuffled.get(i);
                    grants.put(winner, copyStacks(rewardTemplates));
                }
            }
            case "LOTTERY_PER_ITEM" -> {
                List<UUID> pool = new ArrayList<>();
                for (ItemStack item : rewardTemplates) {
                    if (pool.isEmpty()) {
                        pool.addAll(candidateUuids);
                        Collections.shuffle(pool, RANDOM);
                    }
                    UUID winner = pool.removeFirst();
                    grants.computeIfAbsent(winner, k -> new ArrayList<>()).add(item.copy());
                }
            }
            default -> {
                for (UUID u : candidateUuids) {
                    grants.put(u, copyStacks(rewardTemplates));
                }
            }
        }

        int directDeliveredPlayers = 0;
        int boxedPlayers = 0;
        for (Map.Entry<UUID, List<ItemStack>> entry : grants.entrySet()) {
            UUID uuid = entry.getKey();
            List<ItemStack> items = entry.getValue();
            List<String> itemSnbtList = BossRewardEditMenu.serializeItems(registries, items);
            ServerPlayer online = server.getPlayerList().getPlayer(uuid);
            String playerName = online != null ? online.getGameProfile().getName() : "";

            // 配布された報酬は常に専用受け取りボックスへ格納し、/event reward で受け取れるようにする
            store.storePlayerRewardOverflow(uuid, playerName, itemSnbtList);
            boxedPlayers++;

            if (online != null) {
                online.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.MASTER, 0.85f, 1.1f);
                online.sendSystemMessage(TextFormatUtil.parse(String.format(
                        "&6&l[ボス報酬] &aボス討伐報酬 (&b%d枠&a) が専用受け取りボックスに届きました！",
                        itemSnbtList.size()
                )));
                sendRewardBoxButton(online);
            }
        }

        final String pidFinal = preset.id;
        final int totalWinners = grants.size();
        final int directFinal = directDeliveredPlayers;
        final int boxFinal = boxedPlayers;
        final String modeLabel = formatRewardModeLabel(mode, preset.rewardWinnerCount);
        source.sendSuccess(() -> TextFormatUtil.parse(String.format(
                "&6[BossReward] &aボス報酬を配布しました [%s / %s] &7(対象: %d人 — 直接付与完了: %d人, 受け取りBOX保管: %d人)",
                pidFinal, modeLabel, totalWinners, directFinal, boxFinal
        )), true);
        return true;
    }

    private static void applyBossEnvironment(ServerLevel level, StateStore.BossEventPreset preset) {
        if (level == null || preset == null) {
            return;
        }
        if (preset.arenaTimeOfDay >= 0L) {
            level.setDayTime(preset.arenaTimeOfDay);
        }
        String weather = preset.arenaWeather == null ? "KEEP" : preset.arenaWeather.trim().toUpperCase();
        switch (weather) {
            case "CLEAR" -> level.setWeatherParameters(6000, 0, false, false);
            case "RAIN" -> level.setWeatherParameters(0, 6000, true, false);
            case "THUNDER" -> level.setWeatherParameters(0, 6000, true, true);
            default -> {
            }
        }
    }

    public static String formatRewardModeLabel(String mode, int winnerCount) {
        if ("LOTTERY_SET".equalsIgnoreCase(mode)) {
            return "抽選(" + winnerCount + "人にセット)";
        }
        if ("LOTTERY_PER_ITEM".equalsIgnoreCase(mode)) {
            return "抽選(1枠ずつ個別)";
        }
        return "参加者全員配布";
    }

    private static List<ItemStack> copyStacks(List<ItemStack> src) {
        List<ItemStack> copy = new ArrayList<>(src.size());
        for (ItemStack s : src) {
            copy.add(s.copy());
        }
        return copy;
    }

    private static void sendRewardBoxButton(ServerPlayer player) {
        Component claimBtn = Component.literal("▶ [ここをクリックして専用受け取りボックスを開く (/event reward)]")
                .withStyle(style -> style
                        .withColor(ChatFormatting.GOLD)
                        .withBold(true)
                        .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/event reward"))
                        .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal("クリックで1回限りの報酬受け取りボックスを開きます"))));
        player.sendSystemMessage(claimBtn);
    }

    public void onPlayerJoin(ServerPlayer player) {
        if (player == null || player.getServer() == null) {
            return;
        }
        MinecraftServer server = player.getServer();
        StateStore store = StateStore.getInstance();

        StateStore.SavedPlayerState pending = store.consumePendingRestore(player.getUUID());
        if (pending != null) {
            restorePlayerState(server, player, pending);
            player.sendSystemMessage(TextFormatUtil.parse("&6[Event] &aボスイベント終了に伴い、元の座標とリスポーン地点を復元しました。"));
        }

        StateStore.PlayerRewardBox rewardBox = store.getPlayerRewardBox(player.getUUID());
        if (rewardBox != null && !rewardBox.claimed && !rewardBox.itemSnbtList.isEmpty()) {
            player.sendSystemMessage(TextFormatUtil.parse(String.format(
                    "&6&l[ボス報酬] &e未受け取りのボス報酬 (&b%d枠&e) が専用ボックスに届いています！",
                    rewardBox.itemSnbtList.size()
            )));
            sendRewardBoxButton(player);
        }

        if (!isBossEventActive()) {
            if (isTeaserCountdownActive()) {
                syncTeaserBossBar(server);
            }
            return;
        }

        syncBossBarForAll(server);

        StateStore.BossEventPreset preset = store.getActiveBossPreset();
        if (preset.lateJoinSpectatorEnabled && !store.isSavedBossParticipant(player.getUUID())) {
            store.addLateJoinSpectator(player.getUUID());
            player.setGameMode(GameType.SPECTATOR);
            attachToRandomOp(server, player);

            BossLeaveItem.removeLeaveItems(player);
            ItemStack leaveItem = BossLeaveItem.createLeaveItem();
            if (!player.getInventory().add(leaveItem)) {
                player.drop(leaveItem, false);
            }

            if (preset.lateJoinSpectatorMessage != null && !preset.lateJoinSpectatorMessage.isBlank()) {
                player.sendSystemMessage(TextFormatUtil.parse(preset.lateJoinSpectatorMessage));
            }
            Component leaveButton = Component.literal("▶ [ここをクリックして観戦を離脱し通常参加する]")
                    .withStyle(style -> style
                            .withColor(ChatFormatting.YELLOW)
                            .withBold(true)
                            .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/event boss-leave"))
                            .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal("クリックでランダムTPして通常参加を開始します"))));
            player.sendSystemMessage(leaveButton);
        }
    }

    public void onPlayerLeave(ServerPlayer player) {
        if (player != null) {
            if (emergencyBossBar != null) {
                emergencyBossBar.removePlayer(player);
            }
            if (teaserBossBar != null) {
                teaserBossBar.removePlayer(player);
            }
        }
    }

    public boolean canLeaveSpectating(ServerPlayer player) {
        if (player == null) {
            return false;
        }
        if (StateStore.getInstance().isLateJoinSpectator(player.getUUID())) {
            return true;
        }
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            if (BossLeaveItem.isLeaveItem(player.getInventory().getItem(i))) {
                return true;
            }
        }
        return false;
    }

    public boolean leaveSpectatingAndStart(ServerPlayer player) {
        if (player == null || player.getServer() == null) {
            return false;
        }
        if (!canLeaveSpectating(player)) {
            player.sendSystemMessage(TextFormatUtil.parse("&c[Event] 現在離脱可能な観戦状態ではありません。"));
            return false;
        }
        StateStore.getInstance().removeLateJoinSpectator(player.getUUID());
        BossLeaveItem.removeLeaveItems(player);
        player.setCamera(player);
        player.setGameMode(GameType.SURVIVAL);
        if (emergencyBossBar != null) {
            emergencyBossBar.removePlayer(player);
        }
        return EventStartManager.getInstance().executeSinglePlayerStart(player.getServer(), player);
    }

    public void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (BossLeaveItem.isLeaveItem(event.getItemStack())) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.SUCCESS);
            leaveSpectatingAndStart(player);
        }
    }

    public void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (BossLeaveItem.isLeaveItem(event.getItemStack())) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.SUCCESS);
            leaveSpectatingAndStart(player);
        }
    }

    public void onItemToss(ItemTossEvent event) {
        if (event.getPlayer() instanceof ServerPlayer player && BossLeaveItem.isLeaveItem(event.getEntity().getItem())) {
            event.setCanceled(true);
            leaveSpectatingAndStart(player);
        }
    }

    private void syncTeaserBossBar(MinecraftServer server) {
        if (server == null) {
            return;
        }
        StateStore store = StateStore.getInstance();
        StateStore.BossTeaserSnapshot teaser = store.getBossTeaserState();
        if (!teaser.active()) {
            clearTeaserBossBar();
            return;
        }
        StateStore.BossEventPreset preset = store.getBossPreset(teaser.presetId());
        if (preset == null) {
            preset = store.getActiveBossPreset();
        }
        if (!preset.showTeaserCountdown) {
            clearTeaserBossBar();
            return;
        }
        long remainSec = Math.max(0L, (teaser.targetEpochMs() - System.currentTimeMillis() + 999L) / 1000L);
        String text = String.format("&4&l⚠ 異変発生まで &c%02d:%02d ⚠", remainSec / 60L, remainSec % 60L);
        if (teaserBossBar == null) {
            teaserBossBar = new ServerBossEvent(TextFormatUtil.parse(text), BossEvent.BossBarColor.PURPLE, BossEvent.BossBarOverlay.PROGRESS);
            teaserBossBar.setVisible(true);
        }
        teaserBossBar.setName(TextFormatUtil.parse(text));
        float progress = teaser.durationMs() > 0L
                ? Math.clamp((float) (teaser.targetEpochMs() - System.currentTimeMillis()) / (float) teaser.durationMs(), 0.0f, 1.0f)
                : 1.0f;
        teaserBossBar.setProgress(progress);

        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            boolean rec = PlayerModeManager.getInstance().isRecordingMode(player);
            if (!preset.showBossBarToRecordingMode && rec) {
                teaserBossBar.removePlayer(player);
            } else if (!teaserBossBar.getPlayers().contains(player)) {
                teaserBossBar.addPlayer(player);
            }
        }
    }

    private void clearTeaserBossBar() {
        if (teaserBossBar != null) {
            teaserBossBar.removeAllPlayers();
            teaserBossBar.setVisible(false);
            teaserBossBar = null;
        }
    }

    public void syncBossBarForAll(MinecraftServer server) {
        if (server == null) {
            return;
        }
        if (!isBossEventActive()) {
            clearBossBar();
            syncTeaserBossBar(server);
            return;
        }
        StateStore.BossEventPreset preset = StateStore.getInstance().getActiveBossPreset();
        boolean battle = EventStartManager.getInstance().getEventStatus() == StateStore.EventStatus.BOSS_BATTLE;
        String text = battle ? preset.battleBossBarText : preset.waitingBossBarText;
        BossEvent.BossBarColor color = parseBossColor(preset.bossBarColor);
        BossEvent.BossBarOverlay overlay = parseBossOverlay(preset.bossBarOverlay);
        if (emergencyBossBar == null) {
            emergencyBossBar = new ServerBossEvent(TextFormatUtil.parse(text), color, overlay);
            emergencyBossBar.setVisible(true);
        }
        emergencyBossBar.setName(TextFormatUtil.parse(text));
        emergencyBossBar.setColor(color);
        emergencyBossBar.setOverlay(overlay);
        emergencyBossBar.setDarkenScreen(battle && preset.darkenScreen);
        emergencyBossBar.setProgress(1.0f);

        boolean showToRec = preset.showBossBarToRecordingMode;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            boolean rec = PlayerModeManager.getInstance().isRecordingMode(player);
            if (!showToRec && rec) {
                emergencyBossBar.removePlayer(player);
            } else if (!emergencyBossBar.getPlayers().contains(player)) {
                emergencyBossBar.addPlayer(player);
            }
        }
    }

    private static BossEvent.BossBarColor parseBossColor(String raw) {
        if (raw == null) {
            return BossEvent.BossBarColor.RED;
        }
        try {
            return BossEvent.BossBarColor.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return BossEvent.BossBarColor.RED;
        }
    }

    private static BossEvent.BossBarOverlay parseBossOverlay(String raw) {
        if (raw == null) {
            return BossEvent.BossBarOverlay.NOTCHED_10;
        }
        try {
            return BossEvent.BossBarOverlay.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return BossEvent.BossBarOverlay.NOTCHED_10;
        }
    }

    private void clearBossBar() {
        if (emergencyBossBar != null) {
            emergencyBossBar.setDarkenScreen(false);
            emergencyBossBar.removeAllPlayers();
            emergencyBossBar.setVisible(false);
            emergencyBossBar = null;
        }
    }

    private void ensureSpectatorCameras(MinecraftServer server) {
        for (String uuidStr : StateStore.getInstance().getLateJoinSpectators()) {
            ServerPlayer spec = server.getPlayerList().getPlayer(UUID.fromString(uuidStr));
            if (spec != null && spec.gameMode.getGameModeForPlayer() == GameType.SPECTATOR) {
                if (spec.getCamera() == spec || !spec.getCamera().isAlive()) {
                    attachToRandomOp(server, spec);
                }
            }
        }
    }

    private static void attachToRandomOp(MinecraftServer server, ServerPlayer spectator) {
        List<ServerPlayer> ops = new ArrayList<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (!p.getUUID().equals(spectator.getUUID()) && p.hasPermissions(2) && p.gameMode.getGameModeForPlayer() != GameType.SPECTATOR) {
                ops.add(p);
            }
        }
        if (ops.isEmpty()) {
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                if (!p.getUUID().equals(spectator.getUUID())) {
                    ops.add(p);
                }
            }
        }
        if (!ops.isEmpty()) {
            ServerPlayer target = ops.get(RANDOM.nextInt(ops.size()));
            spectator.teleportTo(target.serverLevel(), target.getX(), target.getY(), target.getZ(), target.getYRot(), target.getXRot());
            spectator.setCamera(target);
        }
    }

    private static StateStore.SavedPlayerState capturePlayerState(ServerPlayer player) {
        StateStore.SavedPlayerState state = new StateStore.SavedPlayerState();
        state.dimension = player.serverLevel().dimension().location().toString();
        state.x = player.getX();
        state.y = player.getY();
        state.z = player.getZ();
        state.yRot = player.getYRot();
        state.xRot = player.getXRot();
        state.gameMode = player.gameMode.getGameModeForPlayer().getName();
        BlockPos respawnPos = player.getRespawnPosition();
        if (respawnPos != null) {
            state.hasRespawn = true;
            state.respawnDimension = player.getRespawnDimension().location().toString();
            state.respawnX = respawnPos.getX();
            state.respawnY = respawnPos.getY();
            state.respawnZ = respawnPos.getZ();
            state.respawnAngle = player.getRespawnAngle();
            state.respawnForced = player.isRespawnForced();
        }
        return state;
    }

    private static void restorePlayerState(MinecraftServer server, ServerPlayer player, StateStore.SavedPlayerState state) {
        BossLeaveItem.removeLeaveItems(player);
        player.setCamera(player);
        if (state.hasRespawn) {
            ResourceLocation rDimId = ResourceLocation.tryParse(state.respawnDimension);
            ResourceKey<Level> rKey = rDimId != null ? ResourceKey.create(Registries.DIMENSION, rDimId) : Level.OVERWORLD;
            player.setRespawnPosition(rKey, new BlockPos(state.respawnX, state.respawnY, state.respawnZ), state.respawnAngle, state.respawnForced, false);
        } else {
            player.setRespawnPosition(Level.OVERWORLD, null, 0.0f, false, false);
        }

        ResourceLocation dimId = ResourceLocation.tryParse(state.dimension);
        ServerLevel targetLevel = dimId != null ? server.getLevel(ResourceKey.create(Registries.DIMENSION, dimId)) : server.getLevel(Level.OVERWORLD);
        if (targetLevel != null) {
            player.resetFallDistance();
            player.setDeltaMovement(0, 0, 0);
            player.teleportTo(targetLevel, state.x, state.y, state.z, state.yRot, state.xRot);
        }
        GameType gm = GameType.byName(state.gameMode, GameType.SURVIVAL);
        player.setGameMode(gm);
    }
}
