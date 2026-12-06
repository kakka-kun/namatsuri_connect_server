package com.namatsuri.discordlink.start;

import com.namatsuri.discordlink.config.DiscordLinkConfig;
import com.namatsuri.discordlink.home.HomeManager;
import com.namatsuri.discordlink.start.boss.BossEventManager;
import com.namatsuri.discordlink.util.TextFormatUtil;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * アスレチック（パルクール）用の中間地点（チェックポイント）管理マネージャー。
 * 登録された中間地点に近づくと自動記録され、/event cp でいつでも最新の中間地点へ戻れる。
 */
public final class CheckpointManager {
    private static final CheckpointManager INSTANCE = new CheckpointManager();
    private static final double TRIGGER_RADIUS_SQ = 2.25 * 2.25;

    private final Map<String, CheckpointPoint> checkpoints = new LinkedHashMap<>();
    private final Map<UUID, String> playerLastCheckpointKey = new ConcurrentHashMap<>();
    private int tickCounter = 0;

    public record CheckpointPoint(
            String name,
            String dimension,
            double x,
            double y,
            double z,
            float yRot,
            float xRot
    ) {
    }

    private CheckpointManager() {
    }

    public static CheckpointManager getInstance() {
        return INSTANCE;
    }

    public void onServerTick(MinecraftServer server) {
        if (server == null || checkpoints.isEmpty()) {
            return;
        }
        if (isOnlyDuringBossEvent() && !BossEventManager.getInstance().isBossEventActive()) {
            return;
        }
        tickCounter++;
        if (tickCounter < 5) {
            return;
        }
        tickCounter = 0;

        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player.isSpectator()) {
                continue;
            }
            String dim = player.serverLevel().dimension().location().toString();
            for (Map.Entry<String, CheckpointPoint> entry : checkpoints.entrySet()) {
                CheckpointPoint cp = entry.getValue();
                if (!dim.equals(cp.dimension())) {
                    continue;
                }
                double dx = player.getX() - cp.x();
                double dy = player.getY() - cp.y();
                double dz = player.getZ() - cp.z();
                if (dx * dx + dz * dz <= TRIGGER_RADIUS_SQ && Math.abs(dy) <= 2.5) {
                    String prev = playerLastCheckpointKey.get(player.getUUID());
                    if (!entry.getKey().equals(prev)) {
                        playerLastCheckpointKey.put(player.getUUID(), entry.getKey());
                        if (BossEventManager.getInstance().isBossEventActive() && isUpdateBossRespawn()) {
                            BlockPos cpBlockPos = BlockPos.containing(cp.x(), cp.y(), cp.z());
                            player.setRespawnPosition(player.serverLevel().dimension(), cpBlockPos, cp.yRot(), true, false);
                        }
                        player.playNotifySound(SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.MASTER, 0.8f, 1.3f);
                        player.sendSystemMessage(TextFormatUtil.parse(
                                "&6[中間地点] &aチェックポイント「&e" + cp.name() + "&a」を通過しました！ &7(/event cp で戻れます)"
                        ));
                    }
                    break;
                }
            }
        }
    }

    public static boolean isOnlyDuringBossEvent() {
        return !DiscordLinkConfig.SPEC.isLoaded() || DiscordLinkConfig.INSTANCE.checkpointOnlyDuringBossEvent.get();
    }

    public static boolean isUpdateBossRespawn() {
        return !DiscordLinkConfig.SPEC.isLoaded() || DiscordLinkConfig.INSTANCE.checkpointUpdateBossRespawn.get();
    }

    public void clearPlayerProgress() {
        playerLastCheckpointKey.clear();
    }

    public boolean setCheckpointHere(ServerPlayer player, String rawName) {
        if (player == null) {
            return false;
        }
        String name = rawName == null ? "" : rawName.trim();
        if (name.isEmpty()) {
            player.sendSystemMessage(TextFormatUtil.parse("&c[Checkpoint] 中間地点名を指定してください。例: /event checkpoint set cp1"));
            return false;
        }
        String key = name.toLowerCase(Locale.ROOT);
        CheckpointPoint cp = new CheckpointPoint(
                name,
                player.serverLevel().dimension().location().toString(),
                player.getX(),
                player.getY(),
                player.getZ(),
                player.getYRot(),
                player.getXRot()
        );
        checkpoints.put(key, cp);
        player.sendSystemMessage(TextFormatUtil.parse(String.format(
                "&6[Checkpoint] &a中間地点「&e%s&a」を現在位置に設定しました &7(%s: %.1f, %.1f, %.1f)",
                name, HomeManager.formatDimensionName(cp.dimension()), cp.x(), cp.y(), cp.z()
        )));
        return true;
    }

    public boolean removeCheckpoint(CommandSourceStack source, String rawName) {
        String key = rawName == null ? "" : rawName.trim().toLowerCase(Locale.ROOT);
        CheckpointPoint removed = checkpoints.remove(key);
        if (removed == null) {
            source.sendFailure(TextFormatUtil.parse("&c[Checkpoint] 中間地点「" + rawName + "」が見つかりません。"));
            return false;
        }
        source.sendSuccess(() -> TextFormatUtil.parse("&6[Checkpoint] &e中間地点「" + removed.name() + "」を削除しました。"), true);
        return true;
    }

    public void clearAll(CommandSourceStack source) {
        checkpoints.clear();
        playerLastCheckpointKey.clear();
        source.sendSuccess(() -> TextFormatUtil.parse("&6[Checkpoint] &7すべての中間地点をクリアしました。"), true);
    }

    public Set<String> getCheckpointKeys() {
        return checkpoints.keySet();
    }

    public int sendList(CommandSourceStack source) {
        if (checkpoints.isEmpty()) {
            source.sendSuccess(() -> TextFormatUtil.parse("&6[Checkpoint] &7登録されている中間地点はありません。"), false);
            return 1;
        }
        source.sendSuccess(() -> TextFormatUtil.parse("&6[Checkpoint] &f登録済み中間地点一覧 (" + checkpoints.size() + "件):"), false);
        for (CheckpointPoint cp : checkpoints.values()) {
            source.sendSuccess(() -> TextFormatUtil.parse(String.format(
                    " &7• &e%s &7(%s: %.1f, %.1f, %.1f)",
                    cp.name(), HomeManager.formatDimensionName(cp.dimension()), cp.x(), cp.y(), cp.z()
            )), false);
        }
        return 1;
    }

    public boolean teleportToLastCheckpoint(ServerPlayer player) {
        if (player == null || player.getServer() == null) {
            return false;
        }
        if (isOnlyDuringBossEvent() && !BossEventManager.getInstance().isBossEventActive()) {
            player.sendSystemMessage(TextFormatUtil.parse("&c[中間地点] チェックポイントTPはボスイベント中のみ使用できます。"));
            return false;
        }
        String key = playerLastCheckpointKey.get(player.getUUID());
        CheckpointPoint cp = key != null ? checkpoints.get(key) : null;
        if (cp == null) {
            player.sendSystemMessage(TextFormatUtil.parse("&c[中間地点] まだ通過した中間地点がありません。"));
            return false;
        }
        ResourceLocation dimId = ResourceLocation.tryParse(cp.dimension());
        ServerLevel level = dimId != null
                ? player.getServer().getLevel(ResourceKey.create(Registries.DIMENSION, dimId))
                : player.serverLevel();
        if (level == null) {
            return false;
        }
        player.resetFallDistance();
        player.setDeltaMovement(0, 0, 0);
        player.teleportTo(level, cp.x(), cp.y(), cp.z(), cp.yRot(), cp.xRot());
        player.playNotifySound(SoundEvents.ENDERMAN_TELEPORT, SoundSource.MASTER, 0.7f, 1.1f);
        player.sendSystemMessage(TextFormatUtil.parse("&6[中間地点] &aチェックポイント「&e" + cp.name() + "&a」に戻りました。"));
        return true;
    }
}
