package com.namatsuri.discordlink.spawn;

import com.namatsuri.discordlink.config.StateStore;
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
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/**
 * 「初参加時の初期スポーン地点」と「ベッド未設定・破壊時の死亡リスポーン地点（村／主拠点連携）」を分離管理するマネージャー。
 */
public final class SpawnLocationManager {
    private static final SpawnLocationManager INSTANCE = new SpawnLocationManager();

    private SpawnLocationManager() {
    }

    public static SpawnLocationManager getInstance() {
        return INSTANCE;
    }

    public record ResolvedDestination(String label, String dimension, double x, double y, double z, float yRot, float xRot) {
    }

    /**
     * 初参加ログイン時に、初期スポーン地点が設定されていればそこへ移動させる。
     */
    public void onFirstJoinSpawn(ServerPlayer player) {
        if (player == null || player.getServer() == null) {
            return;
        }
        if (BossEventManager.getInstance().isBossEventActive()) {
            return;
        }
        StateStore.SpawnPointSnapshot initial = StateStore.getInstance().getInitialSpawn();
        if (!initial.enabled()) {
            return;
        }
        HomeManager.teleportPlayerSafely(
                player,
                initial.dimension(),
                initial.x(),
                initial.y(),
                initial.z(),
                initial.yRot(),
                initial.xRot(),
                false
        );
    }

    /**
     * 死亡リスポーン時、有効な個人ベッド／リスポーンアンカーがないプレイヤーを
     * デフォルトリスポーン地点（未設定時は主拠点＝村）へ移動させる。
     */
    public void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.isEndConquered() || !(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        if (BossEventManager.getInstance().isBossEventActive()
                && StateStore.getInstance().getActiveBossPreset().setWorldAndPlayerRespawn) {
            return;
        }
        if (hasUsedPersonalRespawn(server, player)) {
            return;
        }
        ResolvedDestination dest = resolveEffectiveRespawn();
        if (dest == null) {
            return;
        }
        HomeManager.teleportPlayerSafely(
                player,
                dest.dimension(),
                dest.x(),
                dest.y(),
                dest.z(),
                dest.yRot(),
                dest.xRot(),
                false
        );
    }

    public ResolvedDestination resolveEffectiveRespawn() {
        StateStore store = StateStore.getInstance();
        StateStore.SpawnPointSnapshot custom = store.getDefaultRespawn();
        if (custom.enabled()) {
            return new ResolvedDestination(
                    "個別設定リスポーン地点",
                    custom.dimension(),
                    custom.x(),
                    custom.y(),
                    custom.z(),
                    custom.yRot(),
                    custom.xRot()
            );
        }
        StateStore.HomeEntry mainHome = store.getMainHomeEntry();
        if (mainHome != null) {
            return new ResolvedDestination(
                    "主拠点「" + mainHome.name + "」",
                    mainHome.dimension,
                    mainHome.x,
                    mainHome.y,
                    mainHome.z,
                    mainHome.yRot,
                    mainHome.xRot
            );
        }
        return null;
    }

    private static boolean hasUsedPersonalRespawn(MinecraftServer server, ServerPlayer player) {
        BlockPos respawnPos = player.getRespawnPosition();
        if (respawnPos == null) {
            return false;
        }
        ResourceKey<Level> respawnDim = player.getRespawnDimension();
        if (player.isRespawnForced()) {
            return player.serverLevel().dimension().equals(respawnDim);
        }
        if (!player.serverLevel().dimension().equals(respawnDim)) {
            return false;
        }
        ServerLevel rLevel = server.getLevel(respawnDim);
        if (rLevel == null) {
            return false;
        }
        BlockState state = rLevel.getBlockState(respawnPos);
        boolean validBlock = state.getBlock() instanceof BedBlock || state.getBlock() instanceof RespawnAnchorBlock;
        if (!validBlock) {
            return false;
        }
        double dx = player.getX() - (respawnPos.getX() + 0.5);
        double dy = player.getY() - respawnPos.getY();
        double dz = player.getZ() - (respawnPos.getZ() + 0.5);
        return (dx * dx + dz * dz) <= 36.0 && Math.abs(dy) <= 5.0;
    }

    public int setInitialHere(ServerPlayer player) {
        String dim = player.serverLevel().dimension().location().toString();
        StateStore.getInstance().setInitialSpawn(dim, player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot());
        player.sendSystemMessage(TextFormatUtil.parse(String.format(
                "&6[Spawn] &a初参加時の初期スポーン地点を現在位置に設定しました: &b%s (%.1f, %.1f, %.1f)",
                HomeManager.formatDimensionName(dim), player.getX(), player.getY(), player.getZ()
        )));
        return 1;
    }

    public int setInitialPos(CommandSourceStack source, BlockPos pos, float yaw, float pitch) {
        String dim = source.getLevel().dimension().location().toString();
        double x = pos.getX() + 0.5;
        double y = pos.getY();
        double z = pos.getZ() + 0.5;
        StateStore.getInstance().setInitialSpawn(dim, x, y, z, yaw, pitch);
        source.sendSuccess(() -> TextFormatUtil.parse(String.format(
                "&6[Spawn] &a初参加時の初期スポーン地点を設定しました: &b%s (%.1f, %.1f, %.1f)",
                HomeManager.formatDimensionName(dim), x, y, z
        )), true);
        return 1;
    }

    public int clearInitial(CommandSourceStack source) {
        StateStore.getInstance().clearInitialSpawn();
        source.sendSuccess(() -> TextFormatUtil.parse("&6[Spawn] &7初期スポーン地点の個別設定を解除しました（バニラ初期スポーンを使用）。"), true);
        return 1;
    }

    public int setRespawnHere(ServerPlayer player) {
        String dim = player.serverLevel().dimension().location().toString();
        StateStore.getInstance().setDefaultRespawn(dim, player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot());
        player.sendSystemMessage(TextFormatUtil.parse(String.format(
                "&6[Spawn] &aベッド未設定時の死亡リスポーン地点（村）を現在位置に設定しました: &b%s (%.1f, %.1f, %.1f)",
                HomeManager.formatDimensionName(dim), player.getX(), player.getY(), player.getZ()
        )));
        return 1;
    }

    public int setRespawnPos(CommandSourceStack source, BlockPos pos, float yaw, float pitch) {
        String dim = source.getLevel().dimension().location().toString();
        double x = pos.getX() + 0.5;
        double y = pos.getY();
        double z = pos.getZ() + 0.5;
        StateStore.getInstance().setDefaultRespawn(dim, x, y, z, yaw, pitch);
        source.sendSuccess(() -> TextFormatUtil.parse(String.format(
                "&6[Spawn] &aベッド未設定時の死亡リスポーン地点を設定しました: &b%s (%.1f, %.1f, %.1f)",
                HomeManager.formatDimensionName(dim), x, y, z
        )), true);
        return 1;
    }

    public int clearRespawn(CommandSourceStack source) {
        StateStore.getInstance().clearDefaultRespawn();
        StateStore.HomeEntry mainHome = StateStore.getInstance().getMainHomeEntry();
        String fallbackMsg = mainHome != null
                ? "主拠点「&e" + mainHome.name + "&7」を自動参照します"
                : "主拠点も未設定のためバニラスポーンを使用します";
        source.sendSuccess(() -> TextFormatUtil.parse("&6[Spawn] &7個別リスポーン設定を解除しました（" + fallbackMsg + "）。"), true);
        return 1;
    }

    public int sendInfo(CommandSourceStack source) {
        StateStore.SpawnPointSnapshot init = StateStore.getInstance().getInitialSpawn();
        String initText = init.enabled()
                ? String.format("&a%s (%.1f, %.1f, %.1f)", HomeManager.formatDimensionName(init.dimension()), init.x(), init.y(), init.z())
                : "&7未設定（バニラ標準の初期スポーン）";

        ResolvedDestination resp = resolveEffectiveRespawn();
        String respText = resp != null
                ? String.format("&a%s &7— &b%s (%.1f, %.1f, %.1f)", resp.label(), HomeManager.formatDimensionName(resp.dimension()), resp.x(), resp.y(), resp.z())
                : "&7未設定（主拠点も未設定のためバニラ標準）";

        source.sendSuccess(() -> TextFormatUtil.parse("&6[Spawn] &f初参加 初期スポーン: " + initText), false);
        source.sendSuccess(() -> TextFormatUtil.parse("&6[Spawn] &f死亡時 リスポーン地点（個人ベッド優先）: " + respText), false);
        return 1;
    }
}
