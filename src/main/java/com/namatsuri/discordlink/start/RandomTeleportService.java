package com.namatsuri.discordlink.start;

import com.namatsuri.discordlink.config.DiscordLinkConfig;
import com.namatsuri.discordlink.config.StateStore;
import com.namatsuri.discordlink.network.ServerVisualBridge;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * 指定された Pos1〜Pos2 範囲内の安全な地点へプレイヤーをランダムテレポートさせるサービス。
 */
public final class RandomTeleportService {
    private RandomTeleportService() {
    }

    public record TeleportResult(int succeeded, int failed, int excludedSkipped, String errorMessage) {
        public TeleportResult(int succeeded, int failed, String errorMessage) {
            this(succeeded, failed, 0, errorMessage);
        }

        public boolean hasError() {
            return errorMessage != null && !errorMessage.isEmpty();
        }
    }

    public static TeleportResult teleportPlayers(MinecraftServer server, Collection<ServerPlayer> targets) {
        return teleportPlayers(server, targets, false);
    }

    public static TeleportResult teleportPlayers(MinecraftServer server, Collection<ServerPlayer> targets, boolean ignoreExclusions) {
        List<ServerPlayer> eligible = new ArrayList<>();
        int excluded = 0;
        if (targets != null) {
            for (ServerPlayer p : targets) {
                if (p == null) {
                    continue;
                }
                if (!ignoreExclusions && PlayerJoinTracker.getInstance().isExcludedFromRandomTp(p)) {
                    excluded++;
                } else {
                    eligible.add(p);
                }
            }
        }
        if (eligible.isEmpty()) {
            return new TeleportResult(0, 0, excluded, "");
        }

        StateStore.TpAreaSnapshot area = StateStore.getInstance().getTpArea();
        if (!area.isComplete()) {
            return new TeleportResult(0, eligible.size(), excluded, "TP範囲 (Pos1 / Pos2) が未設定です。/event wand で金の斧を入手し、左クリック(Pos1)・右クリック(Pos2)で範囲を指定してください。");
        }

        ResourceLocation dimId = ResourceLocation.tryParse(area.dimension());
        if (dimId == null) {
            return new TeleportResult(0, eligible.size(), excluded, "保存されているディメンションIDが不正です: " + area.dimension());
        }
        ResourceKey<Level> dimKey = ResourceKey.create(Registries.DIMENSION, dimId);
        ServerLevel level = server.getLevel(dimKey);
        if (level == null) {
            return new TeleportResult(0, eligible.size(), excluded, "ディメンションが見つかりません: " + area.dimension());
        }

        DiscordLinkConfig cfg = DiscordLinkConfig.INSTANCE;
        int maxAttempts = cfg.startTpMaxAttempts.get();
        int minSpacing = cfg.startTpMinSpacingBlocks.get();
        int minSurfaceY = cfg.startTpMinSurfaceY.get();
        boolean giveResistance = cfg.startTpGiveBriefResistance.get();

        RandomSource random = level.getRandom();
        List<BlockPos> usedPositions = new ArrayList<>();
        int succeeded = 0;
        int failed = 0;

        for (ServerPlayer player : eligible) {
            BlockPos safePos = findSafePosition(level, area, random, usedPositions, maxAttempts, minSpacing, minSurfaceY);
            if (safePos == null) {
                failed++;
                continue;
            }
            usedPositions.add(safePos);
            player.resetFallDistance();
            player.setDeltaMovement(0, 0, 0);
            player.teleportTo(level, safePos.getX() + 0.5, safePos.getY(), safePos.getZ() + 0.5, player.getYRot(), player.getXRot());
            if (giveResistance) {
                player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 100, 4, false, false));
            }
            ServerVisualBridge.triggerTeleportFlash(player);
            succeeded++;
        }

        return new TeleportResult(succeeded, failed, excluded, "");
    }

    private static BlockPos findSafePosition(
            ServerLevel level,
            StateStore.TpAreaSnapshot area,
            RandomSource random,
            List<BlockPos> usedPositions,
            int maxAttempts,
            int minSpacing,
            int minSurfaceY
    ) {
        int minX = area.minX();
        int maxX = area.maxX();
        int minZ = area.minZ();
        int maxZ = area.maxZ();
        double minSpacingSq = (double) minSpacing * (double) minSpacing;

        for (int attempt = 0; attempt < maxAttempts; attempt++) {
            int x = minX + random.nextInt(maxX - minX + 1);
            int z = minZ + random.nextInt(maxZ - minZ + 1);

            // 前半の試行では他プレイヤーとの密集を回避
            if (attempt < maxAttempts / 2 && minSpacing > 0 && isTooClose(x, z, usedPositions, minSpacingSq)) {
                continue;
            }

            level.getChunk(x >> 4, z >> 4);
            BlockPos found = findSurfaceSpot(level, x, z, minSurfaceY);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    private static boolean isTooClose(int x, int z, List<BlockPos> usedPositions, double minSpacingSq) {
        for (BlockPos pos : usedPositions) {
            double dx = pos.getX() - x;
            double dz = pos.getZ() - z;
            if (dx * dx + dz * dz < minSpacingSq) {
                return true;
            }
        }
        return false;
    }

    private static BlockPos findSurfaceSpot(ServerLevel level, int x, int z, int minSurfaceY) {
        int surfaceY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        if (surfaceY < minSurfaceY || surfaceY > level.getMaxBuildHeight() - 2) {
            return null;
        }
        BlockPos spot = new BlockPos(x, surfaceY, z);
        if (!level.canSeeSky(spot)) {
            return null;
        }
        return isSafeStandingSpot(level, x, surfaceY, z) ? spot : null;
    }

    public static boolean isSafeStandingSpot(ServerLevel level, int x, int y, int z) {
        BlockPos floorPos = new BlockPos(x, y - 1, z);
        BlockPos feetPos = new BlockPos(x, y, z);
        BlockPos headPos = new BlockPos(x, y + 1, z);

        BlockState floor = level.getBlockState(floorPos);
        BlockState feet = level.getBlockState(feetPos);
        BlockState head = level.getBlockState(headPos);

        if (floor.getCollisionShape(level, floorPos).isEmpty() || !floor.getFluidState().isEmpty() || isHazardousFloor(floor)) {
            return false;
        }
        if (!feet.getCollisionShape(level, feetPos).isEmpty() || !feet.getFluidState().isEmpty() || isHazardousBody(feet)) {
            return false;
        }
        return head.getCollisionShape(level, headPos).isEmpty() && head.getFluidState().isEmpty() && !isHazardousBody(head);
    }

    private static boolean isHazardousFloor(BlockState state) {
        return state.is(Blocks.LAVA)
                || state.is(Blocks.MAGMA_BLOCK)
                || state.is(Blocks.CACTUS)
                || state.is(Blocks.CAMPFIRE)
                || state.is(Blocks.SOUL_CAMPFIRE)
                || state.is(Blocks.POWDER_SNOW)
                || state.is(Blocks.SWEET_BERRY_BUSH)
                || state.is(Blocks.WITHER_ROSE);
    }

    private static boolean isHazardousBody(BlockState state) {
        return state.is(Blocks.FIRE)
                || state.is(Blocks.SOUL_FIRE)
                || state.is(Blocks.COBWEB)
                || state.is(Blocks.POWDER_SNOW)
                || state.is(Blocks.SWEET_BERRY_BUSH)
                || state.is(Blocks.WITHER_ROSE)
                || state.is(Blocks.CACTUS);
    }
}
