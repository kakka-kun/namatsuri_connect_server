package com.namatsuri.discordlink.start.wand;

import com.namatsuri.discordlink.config.StateStore;
import com.namatsuri.discordlink.util.TextFormatUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

/**
 * 専用金の斧による Pos1 / Pos2 の2点範囲指定ハンドラ。
 */
public final class TpWandHandler {
    private TpWandHandler() {
    }

    public static void onLeftClickBlock(PlayerInteractEvent.LeftClickBlock event) {
        if (event.getLevel().isClientSide() || event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (!TpWandItem.isTpWand(event.getItemStack())) {
            return;
        }
        event.setCanceled(true);
        if (!player.hasPermissions(2)) {
            player.sendSystemMessage(TextFormatUtil.parse("&c[Start] このアイテムは管理者(OP)のみ使用できます。"));
            return;
        }

        BlockPos pos = event.getPos();
        String dim = event.getLevel().dimension().location().toString();
        StateStore.getInstance().setTpPos1(dim, pos);
        StateStore.TpAreaSnapshot area = StateStore.getInstance().getTpArea();
        player.sendSystemMessage(TextFormatUtil.parse(String.format(
                "&6[Event] &ePos1 &fを設定しました: &b(%d, %d, %d) &7[%s]%s",
                pos.getX(), pos.getY(), pos.getZ(), dim,
                area.isComplete() ? String.format(" &a(範囲確定: %d ブロック²)", area.horizontalArea()) : ""
        )));
    }

    public static void onBlockBreak(BlockEvent.BreakEvent event) {
        if (event.getLevel().isClientSide()) {
            return;
        }
        if (event.getPlayer() instanceof ServerPlayer player && TpWandItem.isTpWand(player.getMainHandItem())) {
            event.setCanceled(true);
        }
    }

    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.getLevel().isClientSide() || event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (!TpWandItem.isTpWand(event.getItemStack())) {
            return;
        }
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);

        if (!player.hasPermissions(2)) {
            player.sendSystemMessage(TextFormatUtil.parse("&c[Start] このアイテムは管理者(OP)のみ使用できます。"));
            return;
        }

        if (player.isShiftKeyDown()) {
            sendAreaSummary(player);
            return;
        }

        BlockPos pos = event.getPos();
        String dim = event.getLevel().dimension().location().toString();
        StateStore.getInstance().setTpPos2(dim, pos);
        StateStore.TpAreaSnapshot area = StateStore.getInstance().getTpArea();
        player.sendSystemMessage(TextFormatUtil.parse(String.format(
                "&6[Event] &bPos2 &fを設定しました: &b(%d, %d, %d) &7[%s]%s",
                pos.getX(), pos.getY(), pos.getZ(), dim,
                area.isComplete() ? String.format(" &a(範囲確定: %d ブロック²)", area.horizontalArea()) : ""
        )));
    }

    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        if (event.getLevel().isClientSide() || event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (!TpWandItem.isTpWand(event.getItemStack()) || !player.isShiftKeyDown()) {
            return;
        }
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        if (player.hasPermissions(2)) {
            sendAreaSummary(player);
        }
    }

    public static void sendAreaSummary(ServerPlayer player) {
        StateStore.TpAreaSnapshot area = StateStore.getInstance().getTpArea();
        if (!area.hasPos1() && !area.hasPos2()) {
            player.sendSystemMessage(TextFormatUtil.parse("&6[Start] &7TP範囲は未設定です。左クリックでPos1、右クリックでPos2を指定してください。"));
            return;
        }
        String p1 = area.hasPos1() ? String.format("(%d, %d, %d)", area.pos1X(), area.pos1Y(), area.pos1Z()) : "未設定";
        String p2 = area.hasPos2() ? String.format("(%d, %d, %d)", area.pos2X(), area.pos2Y(), area.pos2Z()) : "未設定";
        String dim = area.dimension().isBlank() ? "未設定" : area.dimension();
        player.sendSystemMessage(TextFormatUtil.parse(String.format(
                "&6[Start] &fTP範囲 &7[%s] &ePos1: &f%s &bPos2: &f%s%s",
                dim, p1, p2,
                area.isComplete() ? String.format(" &a(%d ブロック²)", area.horizontalArea()) : " &c(未確定)"
        )));
    }
}
