package com.namatsuri.discordlink.gameplay;

import com.namatsuri.discordlink.config.DiscordLinkConfig;
import com.namatsuri.discordlink.config.StateStore;
import com.namatsuri.discordlink.util.TextFormatUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.neoforged.neoforge.event.entity.EntityMountEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 階段・ハーフブロックに座れる Sit 機能マネージャー（各ユーザーでON/OFF切替可能）。
 */
public final class SitManager {
    private static final SitManager INSTANCE = new SitManager();
    private static final String SEAT_TAG = "namatsuri_sit_seat";

    private final Map<UUID, UUID> playerToSeatEntity = new ConcurrentHashMap<>();

    private SitManager() {
    }

    public static SitManager getInstance() {
        return INSTANCE;
    }

    public void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.getLevel().isClientSide()
                || event.getHand() != InteractionHand.MAIN_HAND
                || !(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (DiscordLinkConfig.SPEC.isLoaded() && !DiscordLinkConfig.INSTANCE.sitEnabled.get()) {
            return;
        }
        if (!StateStore.getInstance().isSitEnabledFor(player.getUUID())) {
            return;
        }
        if (player.isShiftKeyDown() || player.isPassenger() || !player.getMainHandItem().isEmpty()) {
            return;
        }

        BlockPos pos = event.getPos();
        ServerLevel level = player.serverLevel();
        BlockState state = level.getBlockState(pos);
        if (!isSittableBlock(state)) {
            return;
        }
        if (!level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty()) {
            return;
        }

        double seatY = resolveSeatY(pos, state);
        float yaw = resolveSeatYaw(player, state);

        removeSeatFor(player, level);

        ArmorStand seat = new ArmorStand(EntityType.ARMOR_STAND, level);
        seat.setPos(pos.getX() + 0.5, seatY, pos.getZ() + 0.5);
        seat.setYRot(yaw);
        seat.setInvisible(true);
        seat.setNoGravity(true);
        seat.setInvulnerable(true);
        seat.setSilent(true);
        seat.addTag(SEAT_TAG);

        if (level.addFreshEntity(seat)) {
            playerToSeatEntity.put(player.getUUID(), seat.getUUID());
            player.startRiding(seat, true);
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.SUCCESS);
        }
    }

    public void onEntityMount(EntityMountEvent event) {
        if (!event.isDismounting() || !(event.getEntityMounting() instanceof ServerPlayer player)) {
            return;
        }
        Entity mounted = event.getEntityBeingMounted();
        if (mounted != null && mounted.getTags().contains(SEAT_TAG)) {
            playerToSeatEntity.remove(player.getUUID());
            if (player.getServer() != null) {
                player.getServer().execute(() -> {
                    if (!mounted.isRemoved()) {
                        mounted.discard();
                    }
                });
            }
        }
    }

    public void onPlayerLeave(ServerPlayer player) {
        if (player != null) {
            removeSeatFor(player, player.serverLevel());
        }
    }

    public void onServerStopping() {
        playerToSeatEntity.clear();
    }

    private void removeSeatFor(ServerPlayer player, ServerLevel level) {
        UUID seatUuid = playerToSeatEntity.remove(player.getUUID());
        if (seatUuid != null && level != null) {
            Entity existing = level.getEntity(seatUuid);
            if (existing != null) {
                existing.discard();
            }
        }
    }

    private static boolean isSittableBlock(BlockState state) {
        if (state.getBlock() instanceof StairBlock) {
            return state.hasProperty(StairBlock.HALF) && state.getValue(StairBlock.HALF) == Half.BOTTOM;
        }
        if (state.getBlock() instanceof SlabBlock) {
            return state.hasProperty(SlabBlock.TYPE) && state.getValue(SlabBlock.TYPE) == SlabType.BOTTOM;
        }
        return false;
    }

    private static double resolveSeatY(BlockPos pos, BlockState state) {
        if (state.getBlock() instanceof StairBlock || state.getBlock() instanceof SlabBlock) {
            return pos.getY() - 1.25;
        }
        return pos.getY() - 1.20;
    }

    private static float resolveSeatYaw(ServerPlayer player, BlockState state) {
        if (state.getBlock() instanceof StairBlock && state.hasProperty(StairBlock.FACING)) {
            Direction facing = state.getValue(StairBlock.FACING);
            return facing.getOpposite().toYRot();
        }
        return player.getYRot();
    }

    public static void toggleForPlayer(ServerPlayer player) {
        boolean next = !StateStore.getInstance().isSitEnabledFor(player.getUUID());
        setForPlayer(player, next);
    }

    public static void setForPlayer(ServerPlayer player, boolean enabled) {
        StateStore.getInstance().setSitEnabledFor(player.getUUID(), enabled);
        player.sendSystemMessage(TextFormatUtil.parse(
                "&6[Sit] &f階段・ハーフブロックへの着席機能を " + (enabled ? "&aON" : "&cOFF") + " &fにしました。"
        ));
    }
}
