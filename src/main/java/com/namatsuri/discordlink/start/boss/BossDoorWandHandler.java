package com.namatsuri.discordlink.start.boss;

import com.namatsuri.discordlink.config.StateStore;
import com.namatsuri.discordlink.util.TextFormatUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

/**
 * 専用ネザライト剣ワンドによるボス部屋扉の Pos1 / Pos2 範囲指定ハンドラ。
 */
public final class BossDoorWandHandler {
    private BossDoorWandHandler() {
    }

    public static void onLeftClickBlock(PlayerInteractEvent.LeftClickBlock event) {
        if (event.getLevel().isClientSide() || event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer player) || !BossDoorWandItem.isDoorWand(event.getItemStack())) {
            return;
        }
        event.setCanceled(true);
        if (!player.hasPermissions(2)) {
            player.sendSystemMessage(TextFormatUtil.parse("&c[BossConfig] このアイテムは管理者(OP)のみ使用できます。"));
            return;
        }

        BlockPos pos = event.getPos();
        String dim = event.getLevel().dimension().location().toString();
        StateStore.BossEventPreset preset = StateStore.getInstance().getActiveBossPreset();
        if (!dim.equals(preset.doorDimension)) {
            preset.doorHasPos2 = false;
        }
        preset.doorDimension = dim;
        preset.doorHasPos1 = true;
        preset.doorPos1X = pos.getX();
        preset.doorPos1Y = pos.getY();
        preset.doorPos1Z = pos.getZ();
        StateStore.getInstance().saveBossPreset(preset);

        player.sendSystemMessage(TextFormatUtil.parse(String.format(
                "&4[BossConfig] &e扉 Pos1 &fを設定しました [%s]: &b(%d, %d, %d) &7[%s]%s",
                preset.id, pos.getX(), pos.getY(), pos.getZ(), dim,
                preset.isDoorComplete() ? " &a(範囲確定: " + countVolume(preset) + "ブロック)" : ""
        )));
    }

    public static void onBlockBreak(BlockEvent.BreakEvent event) {
        if (event.getLevel().isClientSide()) {
            return;
        }
        if (event.getPlayer() instanceof ServerPlayer player && BossDoorWandItem.isDoorWand(player.getMainHandItem())) {
            event.setCanceled(true);
        }
    }

    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.getLevel().isClientSide() || event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer player) || !BossDoorWandItem.isDoorWand(event.getItemStack())) {
            return;
        }
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);

        if (!player.hasPermissions(2)) {
            player.sendSystemMessage(TextFormatUtil.parse("&c[BossConfig] このアイテムは管理者(OP)のみ使用できます。"));
            return;
        }
        if (player.isShiftKeyDown()) {
            sendDoorSummary(player);
            return;
        }

        BlockPos pos = event.getPos();
        String dim = event.getLevel().dimension().location().toString();
        StateStore.BossEventPreset preset = StateStore.getInstance().getActiveBossPreset();
        if (!dim.equals(preset.doorDimension)) {
            preset.doorHasPos1 = false;
        }
        preset.doorDimension = dim;
        preset.doorHasPos2 = true;
        preset.doorPos2X = pos.getX();
        preset.doorPos2Y = pos.getY();
        preset.doorPos2Z = pos.getZ();
        StateStore.getInstance().saveBossPreset(preset);

        player.sendSystemMessage(TextFormatUtil.parse(String.format(
                "&4[BossConfig] &b扉 Pos2 &fを設定しました [%s]: &b(%d, %d, %d) &7[%s]%s",
                preset.id, pos.getX(), pos.getY(), pos.getZ(), dim,
                preset.isDoorComplete() ? " &a(範囲確定: " + countVolume(preset) + "ブロック)" : ""
        )));
    }

    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        if (event.getLevel().isClientSide() || event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer player)
                || !BossDoorWandItem.isDoorWand(event.getItemStack())
                || !player.isShiftKeyDown()) {
            return;
        }
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        if (player.hasPermissions(2)) {
            sendDoorSummary(player);
        }
    }

    public static void sendDoorSummary(ServerPlayer player) {
        StateStore.BossEventPreset p = StateStore.getInstance().getActiveBossPreset();
        String p1 = p.doorHasPos1 ? String.format("(%d, %d, %d)", p.doorPos1X, p.doorPos1Y, p.doorPos1Z) : "未設定";
        String p2 = p.doorHasPos2 ? String.format("(%d, %d, %d)", p.doorPos2X, p.doorPos2Y, p.doorPos2Z) : "未設定";
        player.sendSystemMessage(TextFormatUtil.parse(String.format(
                "&4[BossConfig] &f扉範囲 [%s] &7[%s] &ePos1: &f%s &bPos2: &f%s &7| &f対象: &e%s",
                p.id, p.doorDimension, p1, p2, p.doorTargetBlock
        )));
    }

    public static long countVolume(StateStore.BossEventPreset p) {
        if (!p.isDoorComplete()) {
            return 0L;
        }
        long dx = Math.abs(p.doorPos1X - p.doorPos2X) + 1L;
        long dy = Math.abs(p.doorPos1Y - p.doorPos2Y) + 1L;
        long dz = Math.abs(p.doorPos1Z - p.doorPos2Z) + 1L;
        return dx * dy * dz;
    }
}
