package com.namatsuri.discordlink.home;

import com.namatsuri.discordlink.config.DiscordLinkConfig;
import com.namatsuri.discordlink.config.StateStore;
import com.namatsuri.discordlink.network.ServerVisualBridge;
import com.namatsuri.discordlink.start.RandomTeleportService;
import com.namatsuri.discordlink.start.boss.BossEventManager;
import com.namatsuri.discordlink.util.TextFormatUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 全員が共有して行き来できる拠点 (/home) の登録・削除・安全テレポートを管理するマネージャー。
 */
public final class HomeManager {
    private static final HomeManager INSTANCE = new HomeManager();
    private final Map<UUID, Long> lastTeleportEpochMs = new ConcurrentHashMap<>();

    private HomeManager() {
    }

    public static HomeManager getInstance() {
        return INSTANCE;
    }

    public static String normalizeKey(String name) {
        return name == null ? "" : name.trim().toLowerCase(Locale.ROOT);
    }

    public boolean createHome(ServerPlayer player, String rawName) {
        if (player == null) {
            return false;
        }
        String name = rawName == null ? "" : rawName.trim();
        if (name.isEmpty()) {
            player.sendSystemMessage(TextFormatUtil.parse("&c[Home] 拠点名を指定してください。例: /home create 拠点1"));
            return false;
        }
        if (name.length() > 32) {
            player.sendSystemMessage(TextFormatUtil.parse("&c[Home] 拠点名は32文字以内で指定してください。"));
            return false;
        }

        String key = normalizeKey(name);
        StateStore store = StateStore.getInstance();
        StateStore.HomeEntry existing = store.getHome(key);
        boolean isOverwrite = false;
        if (existing != null) {
            boolean isOwner = player.getUUID().toString().equals(existing.ownerUuid);
            if (!isOwner && !player.hasPermissions(2)) {
                player.sendSystemMessage(TextFormatUtil.parse(
                        "&c[Home] 拠点「&e" + existing.name + "&c」は &f" + existing.ownerName + " &cが登録済みのため上書きできません。"
                ));
                return false;
            }
            isOverwrite = true;
        }

        StateStore.HomeEntry entry = new StateStore.HomeEntry();
        entry.name = name;
        entry.ownerUuid = player.getUUID().toString();
        entry.ownerName = player.getGameProfile().getName();
        entry.dimension = player.serverLevel().dimension().location().toString();
        entry.x = player.getX();
        entry.y = player.getY();
        entry.z = player.getZ();
        entry.yRot = player.getYRot();
        entry.xRot = player.getXRot();
        entry.createdAtEpochMs = System.currentTimeMillis();

        store.putHome(key, entry);
        player.playNotifySound(SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.MASTER, 0.8f, 1.2f);
        player.sendSystemMessage(TextFormatUtil.parse(String.format(
                "&6[Home] &a拠点「&e%s&a」を%sしました！ &7(%s: %.1f, %.1f, %.1f)",
                entry.name,
                isOverwrite ? "上書き更新" : "登録",
                formatDimensionName(entry.dimension),
                entry.x, entry.y, entry.z
        )));
        return true;
    }

    public boolean deleteHome(ServerPlayer player, String rawName) {
        if (player == null) {
            return false;
        }
        String key = normalizeKey(rawName);
        StateStore store = StateStore.getInstance();
        StateStore.HomeEntry entry = store.getHome(key);
        if (entry == null) {
            player.sendSystemMessage(TextFormatUtil.parse("&c[Home] 拠点「&e" + (rawName == null ? "" : rawName.trim()) + "&c」が見つかりません。"));
            return false;
        }
        boolean isOwner = player.getUUID().toString().equals(entry.ownerUuid);
        if (!isOwner && !player.hasPermissions(2)) {
            player.sendSystemMessage(TextFormatUtil.parse("&c[Home] 他プレイヤーの拠点は削除できません（管理者のみ削除可能）。"));
            return false;
        }
        store.removeHome(key);
        player.playNotifySound(SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.MASTER, 0.7f, 0.9f);
        player.sendSystemMessage(TextFormatUtil.parse("&6[Home] &e拠点「" + entry.name + "」を削除しました。"));
        return true;
    }

    public boolean teleportToHome(ServerPlayer player, String rawName) {
        if (player == null || player.getServer() == null) {
            return false;
        }
        if (BossEventManager.getInstance().isBossEventActive()) {
            player.sendSystemMessage(TextFormatUtil.parse("&c[Home] 緊急ボスイベント中は /home テレポートを使用できません。"));
            return false;
        }

        int cooldownSec = DiscordLinkConfig.INSTANCE.homeTeleportCooldownSeconds.get();
        if (cooldownSec > 0 && !player.hasPermissions(2)) {
            long now = System.currentTimeMillis();
            long last = lastTeleportEpochMs.getOrDefault(player.getUUID(), 0L);
            long remainMs = (last + cooldownSec * 1000L) - now;
            if (remainMs > 0) {
                long remainSec = (remainMs + 999L) / 1000L;
                player.sendSystemMessage(TextFormatUtil.parse("&c[Home] クールダウン中です（あと &e" + remainSec + "秒&c）。"));
                return false;
            }
        }

        StateStore.HomeEntry entry = StateStore.getInstance().getHome(normalizeKey(rawName));
        if (entry == null) {
            player.sendSystemMessage(TextFormatUtil.parse("&c[Home] 拠点「&e" + (rawName == null ? "" : rawName.trim()) + "&c」が見つかりません。"));
            return false;
        }

        MinecraftServer server = player.getServer();
        ResourceLocation dimId = ResourceLocation.tryParse(entry.dimension);
        ResourceKey<Level> dimKey = dimId != null ? ResourceKey.create(Registries.DIMENSION, dimId) : Level.OVERWORLD;
        ServerLevel targetLevel = server.getLevel(dimKey);
        if (targetLevel == null) {
            player.sendSystemMessage(TextFormatUtil.parse("&c[Home] 拠点のディメンションが見つかりません: " + entry.dimension));
            return false;
        }

        int bx = Mth.floor(entry.x);
        int bz = Mth.floor(entry.z);
        targetLevel.getChunk(bx >> 4, bz >> 4);

        SafeDestination dest = resolveSafeDestination(targetLevel, entry.x, entry.y, entry.z);
        if (dest == null) {
            player.sendSystemMessage(TextFormatUtil.parse("&c[Home] 拠点「&e" + entry.name + "&c」の周辺に安全な着地地点が見つかりませんでした。"));
            return false;
        }

        player.resetFallDistance();
        player.setDeltaMovement(0, 0, 0);
        player.teleportTo(targetLevel, dest.x(), dest.y(), dest.z(), entry.yRot, entry.xRot);
        if (DiscordLinkConfig.INSTANCE.homeGiveBriefResistance.get()) {
            player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 60, 4, false, false));
        }
        player.playNotifySound(SoundEvents.ENDERMAN_TELEPORT, SoundSource.MASTER, 0.8f, 1.0f);
        ServerVisualBridge.triggerTeleportFlash(player);
        lastTeleportEpochMs.put(player.getUUID(), System.currentTimeMillis());

        if (dest.adjusted()) {
            player.sendSystemMessage(TextFormatUtil.parse(String.format(
                    "&6[Home] &a拠点「&e%s&a」へ移動しました！ &e(登録地点が埋まっている/浮いていたため近くの安全な場所 %.1f, %.1f, %.1f へ調整)",
                    entry.name, dest.x(), dest.y(), dest.z()
            )));
        } else {
            player.sendSystemMessage(TextFormatUtil.parse(String.format(
                    "&6[Home] &a拠点「&e%s&a」(&7作成者: %s&a) へ移動しました！",
                    entry.name, entry.ownerName
            )));
        }
        return true;
    }

    private record SafeDestination(double x, double y, double z, boolean adjusted) {
    }

    private static SafeDestination resolveSafeDestination(ServerLevel level, double rawX, double rawY, double rawZ) {
        int bx = Mth.floor(rawX);
        int by = Mth.floor(rawY);
        int bz = Mth.floor(rawZ);

        if (by >= level.getMinBuildHeight() + 1 && by <= level.getMaxBuildHeight() - 2) {
            if (RandomTeleportService.isSafeStandingSpot(level, bx, by, bz)) {
                return new SafeDestination(rawX, rawY, rawZ, false);
            }
            // ハーフブロック等の段差上
            if ((rawY - by) > 0.01 && RandomTeleportService.isSafeStandingSpot(level, bx, by + 1, bz)) {
                return new SafeDestination(rawX, rawY, rawZ, false);
            }
        }

        int maxRadius = DiscordLinkConfig.INSTANCE.homeSafeSearchRadius.get();
        int minBuild = level.getMinBuildHeight() + 1;
        int maxBuild = level.getMaxBuildHeight() - 2;

        BlockPos bestPos = null;
        double bestDistSq = Double.MAX_VALUE;

        for (int r = 0; r <= maxRadius; r++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) {
                        continue;
                    }
                    int cx = bx + dx;
                    int cz = bz + dz;
                    level.getChunk(cx >> 4, cz >> 4);

                    for (int dy = 0; dy <= 16; dy++) {
                        int[] yCandidates = dy == 0 ? new int[]{by} : new int[]{by + dy, by - dy};
                        for (int cy : yCandidates) {
                            if (cy < minBuild || cy > maxBuild) {
                                continue;
                            }
                            if (RandomTeleportService.isSafeStandingSpot(level, cx, cy, cz)) {
                                double distSq = dx * dx + (cy - rawY) * (cy - rawY) + dz * dz;
                                if (distSq < bestDistSq) {
                                    bestDistSq = distSq;
                                    bestPos = new BlockPos(cx, cy, cz);
                                }
                            }
                        }
                    }
                }
            }
            if (bestPos != null) {
                return new SafeDestination(bestPos.getX() + 0.5, bestPos.getY(), bestPos.getZ() + 0.5, true);
            }
        }

        // 高空に浮いている場合: 真下方向へスキャン
        for (int cy = Math.min(by, maxBuild); cy >= minBuild; cy--) {
            if (RandomTeleportService.isSafeStandingSpot(level, bx, cy, bz)) {
                return new SafeDestination(bx + 0.5, cy, bz + 0.5, true);
            }
        }

        // 地上フォールバック
        int surfaceY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz);
        if (surfaceY >= minBuild && surfaceY <= maxBuild && RandomTeleportService.isSafeStandingSpot(level, bx, surfaceY, bz)) {
            return new SafeDestination(bx + 0.5, surfaceY, bz + 0.5, true);
        }

        return null;
    }

    public boolean setMainHome(ServerPlayer executor, String rawName) {
        if (executor == null) {
            return false;
        }
        String key = normalizeKey(rawName);
        StateStore store = StateStore.getInstance();
        StateStore.HomeEntry entry = store.getHome(key);
        if (entry == null) {
            executor.sendSystemMessage(TextFormatUtil.parse("&c[Home] 拠点「&e" + (rawName == null ? "" : rawName.trim()) + "&c」が見つかりません。"));
            return false;
        }
        store.setMainHomeKey(key);
        executor.playNotifySound(SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.MASTER, 0.8f, 1.2f);
        executor.sendSystemMessage(TextFormatUtil.parse("&6[Home] &a拠点「&e" + entry.name + "&a」を&6&l主拠点&aに設定しました！"));
        return true;
    }

    public boolean setMainHomeHere(ServerPlayer executor) {
        if (executor == null) {
            return false;
        }
        if (createHome(executor, "主拠点")) {
            StateStore.getInstance().setMainHomeKey(normalizeKey("主拠点"));
            executor.sendSystemMessage(TextFormatUtil.parse("&6[Home] &a現在地を&6&l主拠点&aに設定しました！"));
            return true;
        }
        return false;
    }

    public boolean clearMainHome(ServerPlayer executor) {
        StateStore.getInstance().setMainHomeKey("");
        if (executor != null) {
            executor.sendSystemMessage(TextFormatUtil.parse("&6[Home] &7主拠点の設定を解除しました。"));
        }
        return true;
    }

    public boolean teleportToMainHomeForStart(ServerPlayer player) {
        if (player == null || player.getServer() == null) {
            return false;
        }
        StateStore.HomeEntry entry = StateStore.getInstance().getMainHomeEntry();
        if (entry == null) {
            player.sendSystemMessage(TextFormatUtil.parse("&c[Home] 主拠点がまだ設定されていません。ランダムテレポートをお選びください。"));
            return false;
        }
        MinecraftServer server = player.getServer();
        ResourceLocation dimId = ResourceLocation.tryParse(entry.dimension);
        ResourceKey<Level> dimKey = dimId != null ? ResourceKey.create(Registries.DIMENSION, dimId) : Level.OVERWORLD;
        ServerLevel targetLevel = server.getLevel(dimKey);
        if (targetLevel == null) {
            player.sendSystemMessage(TextFormatUtil.parse("&c[Home] 主拠点のディメンションが見つかりません: " + entry.dimension));
            return false;
        }
        int bx = Mth.floor(entry.x);
        int bz = Mth.floor(entry.z);
        targetLevel.getChunk(bx >> 4, bz >> 4);
        SafeDestination dest = resolveSafeDestination(targetLevel, entry.x, entry.y, entry.z);
        if (dest == null) {
            player.sendSystemMessage(TextFormatUtil.parse("&c[Home] 主拠点「&e" + entry.name + "&c」の周辺に安全な着地地点が見つかりませんでした。"));
            return false;
        }
        player.resetFallDistance();
        player.setDeltaMovement(0, 0, 0);
        player.teleportTo(targetLevel, dest.x(), dest.y(), dest.z(), entry.yRot, entry.xRot);
        player.playNotifySound(SoundEvents.ENDERMAN_TELEPORT, SoundSource.MASTER, 0.8f, 1.0f);
        ServerVisualBridge.triggerTeleportFlash(player);
        player.sendSystemMessage(TextFormatUtil.parse("&6[Home] &a主拠点「&e" + entry.name + "&a」へ移動しました！"));
        return true;
    }

    public static boolean teleportPlayerSafely(
            ServerPlayer player,
            String dimension,
            double x,
            double y,
            double z,
            float yRot,
            float xRot,
            boolean playFx
    ) {
        if (player == null || player.getServer() == null) {
            return false;
        }
        MinecraftServer server = player.getServer();
        ResourceLocation dimId = ResourceLocation.tryParse(dimension);
        ResourceKey<Level> dimKey = dimId != null ? ResourceKey.create(Registries.DIMENSION, dimId) : Level.OVERWORLD;
        ServerLevel targetLevel = server.getLevel(dimKey);
        if (targetLevel == null) {
            return false;
        }
        int bx = Mth.floor(x);
        int bz = Mth.floor(z);
        targetLevel.getChunk(bx >> 4, bz >> 4);
        SafeDestination dest = resolveSafeDestination(targetLevel, x, y, z);
        double tx = dest != null ? dest.x() : x;
        double ty = dest != null ? dest.y() : y;
        double tz = dest != null ? dest.z() : z;

        player.resetFallDistance();
        player.setDeltaMovement(0, 0, 0);
        player.teleportTo(targetLevel, tx, ty, tz, yRot, xRot);
        if (playFx) {
            player.playNotifySound(SoundEvents.ENDERMAN_TELEPORT, SoundSource.MASTER, 0.8f, 1.0f);
            ServerVisualBridge.triggerTeleportFlash(player);
        }
        return true;
    }

    public static String formatDimensionName(String dimId) {
        if (dimId == null) {
            return "不明";
        }
        return switch (dimId) {
            case "minecraft:overworld" -> "オーバーワールド";
            case "minecraft:the_nether" -> "ネザー";
            case "minecraft:the_end" -> "エンド";
            default -> dimId;
        };
    }
}
