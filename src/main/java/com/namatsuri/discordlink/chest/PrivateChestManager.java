package com.namatsuri.discordlink.chest;

import com.namatsuri.discordlink.config.DiscordLinkConfig;
import com.namatsuri.discordlink.config.StateStore;
import com.namatsuri.discordlink.home.HomeManager;
import com.namatsuri.discordlink.network.ServerVisualBridge;
import com.namatsuri.discordlink.util.TextFormatUtil;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.EnderChestBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;

import java.util.Iterator;
import java.util.List;
import java.util.UUID;

/**
 * 設置者本人しか開けない・壊せないカスタム「プライベートチェスト」管理マネージャー。
 * ・1人あたり最大3枠まで（ラージチェストは2枠消費）。
 * ・Carry-On MOD による持ち運びを多層ブロック。
 */
public final class PrivateChestManager {
    private static final String TAG_PRIVATE_CHEST = "namatsuri_private_chest";
    private static int lookTickCounter = 0;

    private PrivateChestManager() {
    }

    /**
     * 視線の先にプライベートチェストがあるプレイヤーへ、ホバー表示（アクションバーまたはビジュアルMOD UI）とパーティクルを送信する。
     */
    public static void onServerTick(MinecraftServer server) {
        if (!isEnabled() || server == null) {
            return;
        }
        lookTickCounter++;
        if (lookTickCounter < 5) {
            return;
        }
        lookTickCounter = 0;

        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            HitResult hit = player.pick(5.0D, 0.0F, false);
            if (hit.getType() != HitResult.Type.BLOCK || !(hit instanceof BlockHitResult bhr)) {
                continue;
            }
            BlockPos pos = bhr.getBlockPos();
            ServerLevel level = player.serverLevel();
            BlockState state = level.getBlockState(pos);
            if (!isChestBlock(state)) {
                continue;
            }
            String dim = level.dimension().location().toString();
            StateStore.PrivateChestEntry entry = resolveChestEntry(level, dim, pos, state);
            if (entry == null) {
                continue;
            }

            boolean isOwner = player.getUUID().toString().equals(entry.ownerUuid);
            if (ServerVisualBridge.hasVisualClient(player)) {
                ServerVisualBridge.sendPrivateChestHover(player, entry.ownerName, isOwner);
            } else {
                String msg = isOwner
                        ? "&6&l🔒 プライベートチェスト &7| &aあなたのチェスト &7(本人専用)"
                        : "&c&l🔒 プライベートチェスト &7| &e所有者: " + entry.ownerName + " &7(開封・破壊不可)";
                player.displayClientMessage(TextFormatUtil.parse(msg), true);
            }

            // 本人の視界にのみ控えめなパーティクルを表示してプライベートチェストであることを示す
            level.sendParticles(
                    player,
                    isOwner ? ParticleTypes.ENCHANT : ParticleTypes.SMOKE,
                    false,
                    pos.getX() + 0.5,
                    pos.getY() + 0.95,
                    pos.getZ() + 0.5,
                    2,
                    0.25,
                    0.15,
                    0.25,
                    0.01
            );
        }
    }

    public static int getMaxSlots() {
        return DiscordLinkConfig.SPEC.isLoaded()
                ? DiscordLinkConfig.INSTANCE.privateChestMaxSlotsPerPlayer.get()
                : 3;
    }

    public static boolean isEnabled() {
        return !DiscordLinkConfig.SPEC.isLoaded() || DiscordLinkConfig.INSTANCE.privateChestEnabled.get();
    }

    public static boolean isChestBlock(BlockState state) {
        if (state == null) {
            return false;
        }
        Block block = state.getBlock();
        return block instanceof ChestBlock && !(block instanceof EnderChestBlock);
    }

    public static boolean isChestItem(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        if (stack.getItem() instanceof BlockItem bi) {
            Block block = bi.getBlock();
            return block instanceof ChestBlock && !(block instanceof EnderChestBlock);
        }
        return false;
    }

    public static boolean isPrivateChestItem(ItemStack stack) {
        if (!isChestItem(stack)) {
            return false;
        }
        CustomData cd = stack.get(DataComponents.CUSTOM_DATA);
        return cd != null && cd.copyTag().getBoolean(TAG_PRIVATE_CHEST);
    }

    public static ItemStack createPrivateChestItem(int count) {
        return convertToPrivateChestItem(new ItemStack(Items.CHEST, Math.max(1, count)));
    }

    public static ItemStack convertToPrivateChestItem(ItemStack baseStack) {
        ItemStack stack = baseStack.copy();
        CompoundTag tag = new CompoundTag();
        CustomData existing = stack.get(DataComponents.CUSTOM_DATA);
        if (existing != null) {
            tag = existing.copyTag();
        }
        tag.putBoolean(TAG_PRIVATE_CHEST, true);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        stack.set(DataComponents.CUSTOM_NAME, TextFormatUtil.parse("&6&l🔒 プライベートチェスト").withStyle(s -> s.withItalic(false)));
        stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        stack.set(DataComponents.LORE, new ItemLore(List.of(
                TextFormatUtil.parse("&f設置した本人だけが開封・破壊できる保護チェスト").withStyle(s -> s.withItalic(false)),
                TextFormatUtil.parse("&7• 上限: 1人3枠まで（ラージチェストは2枠消費）").withStyle(s -> s.withItalic(false)),
                TextFormatUtil.parse("&7• 持ち運び (Carry-On) 不可").withStyle(s -> s.withItalic(false))
        )));
        return stack;
    }

    public static int countInventoryPrivateChests(ServerPlayer player) {
        if (player == null) {
            return 0;
        }
        int total = 0;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack st = player.getInventory().getItem(i);
            if (isPrivateChestItem(st)) {
                total += st.getCount();
            }
        }
        return total;
    }

    /**
     * プレイヤーが通常のチェスト1個を消費してプライベートチェスト1個を作成する (/event pchest craft)。
     */
    public static boolean craftFromVanillaChest(ServerPlayer player) {
        if (player == null) {
            return false;
        }
        if (!isEnabled()) {
            player.sendSystemMessage(TextFormatUtil.parse("&c[PrivateChest] 現在プライベートチェスト機能は無効です。"));
            return false;
        }
        int maxSlots = getMaxSlots();
        int placed = StateStore.getInstance().countPrivateChestsByOwner(player.getUUID());
        int inInv = countInventoryPrivateChests(player);
        if (placed + inInv >= maxSlots) {
            player.sendSystemMessage(TextFormatUtil.parse(String.format(
                    "&c[PrivateChest] 作成上限 (%d枠) に達しています（設置済み: %d枠, 所持中: %d個）。",
                    maxSlots, placed, inInv
            )));
            return false;
        }

        int vanillaSlot = -1;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack st = player.getInventory().getItem(i);
            if (isChestItem(st) && !isPrivateChestItem(st)) {
                vanillaSlot = i;
                break;
            }
        }
        if (vanillaSlot < 0) {
            player.sendSystemMessage(TextFormatUtil.parse("&c[PrivateChest] 変換するには通常のチェスト（バニラ/Quark全種対応）をインベントリに1個以上持ってください。"));
            return false;
        }

        ItemStack sourceOne = player.getInventory().getItem(vanillaSlot).copyWithCount(1);
        player.getInventory().removeItem(vanillaSlot, 1);
        ItemStack priv = convertToPrivateChestItem(sourceOne);
        if (!player.getInventory().add(priv)) {
            player.drop(priv, false);
        }
        player.playNotifySound(SoundEvents.ANVIL_USE, SoundSource.MASTER, 0.7f, 1.3f);
        player.sendSystemMessage(TextFormatUtil.parse(String.format(
                "&6[PrivateChest] &aプライベートチェストを1個作成しました！ &7(設置済み: %d枠 + 所持中: %d個 / 上限: %d枠)",
                placed, inInv + 1, maxSlots
        )));
        return true;
    }

    public static void giveByAdmin(CommandSourceStack source, ServerPlayer target, int count) {
        int amount = Math.clamp(count, 1, 64);
        ItemStack item = createPrivateChestItem(amount);
        if (!target.getInventory().add(item)) {
            target.drop(item, false);
        }
        target.sendSystemMessage(TextFormatUtil.parse("&6[PrivateChest] &a管理者からプライベートチェストを &e" + amount + "個 &a受け取りました。"));
        source.sendSuccess(() -> TextFormatUtil.parse(
                "&6[PrivateChest] &a" + target.getGameProfile().getName() + " にプライベートチェストを " + amount + "個 付与しました。"
        ), true);
    }

    public static void sendStatus(ServerPlayer player) {
        int maxSlots = getMaxSlots();
        List<StateStore.PrivateChestEntry> list = StateStore.getInstance().getPrivateChestsByOwner(player.getUUID());
        int inInv = countInventoryPrivateChests(player);
        player.sendSystemMessage(TextFormatUtil.parse(String.format(
                "&6[PrivateChest] &f設置枠: &e%d / %d枠 &7(ラージチェストは2枠消費) | &f手持ち所持: &b%d個",
                list.size(), maxSlots, inInv
        )));
        for (StateStore.PrivateChestEntry e : list) {
            player.sendSystemMessage(TextFormatUtil.parse(String.format(
                    " &7• &b%s &f(%d, %d, %d)",
                    HomeManager.formatDimensionName(e.dimension), e.x, e.y, e.z
            )));
        }
    }

    /**
     * 設置時の上限チェック・隣接連結チェック・保護登録。
     */
    public static void onBlockPlace(BlockEvent.EntityPlaceEvent event) {
        if (!isEnabled() || event.getLevel().isClientSide() || !(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        Entity entity = event.getEntity();
        BlockPos pos = event.getPos();
        BlockState placedState = event.getPlacedBlock();
        String dim = level.dimension().location().toString();
        StateStore store = StateStore.getInstance();

        // 他人の保護チェスト直下へのホッパー設置をブロック
        if (placedState.is(Blocks.HOPPER)) {
            StateStore.PrivateChestEntry above = store.getPrivateChest(dim, pos.above());
            if (above != null && (!(entity instanceof ServerPlayer p) || !p.getUUID().toString().equals(above.ownerUuid))) {
                event.setCanceled(true);
                if (entity instanceof ServerPlayer p) {
                    p.sendSystemMessage(TextFormatUtil.parse("&c[PrivateChest] 他人のプライベートチェストの下にホッパーは設置できません。"));
                }
                return;
            }
        }

        if (!isChestBlock(placedState)) {
            return;
        }

        if (!(entity instanceof ServerPlayer player)) {
            return;
        }

        ItemStack usedStack = resolvePlacedChestStack(player);
        boolean isPrivItem = isPrivateChestItem(usedStack);

        // 隣接する既存チェストを確認（他人のチェストや通常チェストとの誤連結を防止）
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            BlockPos neighborPos = pos.relative(dir);
            BlockState neighborState = level.getBlockState(neighborPos);
            if (!isChestBlock(neighborState)) {
                continue;
            }
            StateStore.PrivateChestEntry neighborOwner = store.getPrivateChest(dim, neighborPos);
            if (isPrivItem) {
                if (neighborOwner == null) {
                    cancelPlaceWithSync(event, level, pos, player, "&c[PrivateChest] 通常のチェストの隣にはプライベートチェストを連結設置できません。");
                    return;
                }
                if (!player.getUUID().toString().equals(neighborOwner.ownerUuid)) {
                    cancelPlaceWithSync(event, level, pos, player, "&c[PrivateChest] 他人のプライベートチェストの隣には設置できません。");
                    return;
                }
            } else if (neighborOwner != null) {
                cancelPlaceWithSync(event, level, pos, player, "&c[PrivateChest] プライベートチェストの隣に通常のチェストを連結することはできません。");
                return;
            }
        }

        if (!isPrivItem) {
            return;
        }

        int currentCount = store.countPrivateChestsByOwner(player.getUUID());
        int maxSlots = getMaxSlots();
        if (currentCount >= maxSlots) {
            cancelPlaceWithSync(event, level, pos, player, String.format(
                    "&c[PrivateChest] 設置上限 (%d枠) に達しているため設置できません！（ラージチェストは2枠消費します）",
                    maxSlots
            ));
            return;
        }

        StateStore.PrivateChestEntry entry = new StateStore.PrivateChestEntry();
        entry.dimension = dim;
        entry.x = pos.getX();
        entry.y = pos.getY();
        entry.z = pos.getZ();
        entry.ownerUuid = player.getUUID().toString();
        entry.ownerName = player.getGameProfile().getName();
        entry.createdAtEpochMs = System.currentTimeMillis();
        store.putPrivateChest(entry);

        // チェストのブロックエンティティ名を設定し、開いた画面タイトルでもプライベートチェストと分かるようにする
        if (level.getBlockEntity(pos) instanceof net.minecraft.world.level.block.entity.ChestBlockEntity chestBe) {
            chestBe.setComponents(net.minecraft.core.component.DataComponentMap.builder()
                    .addAll(chestBe.components())
                    .set(DataComponents.CUSTOM_NAME, TextFormatUtil.parse("&6&l🔒 プライベートチェスト &7(" + player.getGameProfile().getName() + ")"))
                    .build());
            chestBe.setChanged();
        }
        level.playSound(null, pos, SoundEvents.IRON_DOOR_CLOSE, SoundSource.BLOCKS, 0.7f, 1.35f);

        int newCount = currentCount + 1;
        player.sendSystemMessage(TextFormatUtil.parse(String.format(
                "&6[PrivateChest] &aプライベートチェストを設置しました（現在 &e%d / %d枠 &a使用中）。",
                newCount, maxSlots
        )));
    }

    private static void cancelPlaceWithSync(BlockEvent.EntityPlaceEvent event, ServerLevel level, BlockPos pos, ServerPlayer player, String message) {
        event.setCanceled(true);
        player.sendSystemMessage(TextFormatUtil.parse(message));
        BlockState current = level.getBlockState(pos);
        level.sendBlockUpdated(pos, current, current, 3);
        player.containerMenu.broadcastFullState();
    }

    private static ItemStack resolvePlacedChestStack(ServerPlayer player) {
        ItemStack main = player.getMainHandItem();
        if (isPrivateChestItem(main)) {
            return main;
        }
        ItemStack off = player.getOffhandItem();
        if (isPrivateChestItem(off)) {
            return off;
        }
        if (isChestItem(main)) {
            return main;
        }
        return off;
    }

    /**
     * 右クリック時:
     * 1) 設置者本人以外の開封・操作を完全禁止。
     * 2) Carry-On対策として、素手＋スニークでのCarry-On持ち上げ操作を本人含め完全禁止。
     */
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!isEnabled() || event.getLevel().isClientSide() || !(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        BlockPos pos = event.getPos();
        BlockState state = event.getLevel().getBlockState(pos);
        if (!isChestBlock(state)) {
            return;
        }
        String dim = event.getLevel().dimension().location().toString();
        StateStore.PrivateChestEntry entry = resolveChestEntry(event.getLevel(), dim, pos, state);
        if (entry == null) {
            return;
        }

        if (!player.getUUID().toString().equals(entry.ownerUuid)) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.FAIL);
            if (event.getHand() == InteractionHand.MAIN_HAND) {
                player.sendSystemMessage(TextFormatUtil.parse(
                        "&c[PrivateChest] このチェストは &e" + entry.ownerName + " &c専用のため開けません。"
                ));
            }
            return;
        }

        // Carry-On 持ち運び対策: 素手（両手空またはメインハンド素手）＋スニーク時は Carry-On の持ち上げを防止
        if (DiscordLinkConfig.INSTANCE.privateChestBlockCarryOn.get()
                && player.isShiftKeyDown()
                && player.getMainHandItem().isEmpty()) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.FAIL);
            if (event.getHand() == InteractionHand.MAIN_HAND) {
                player.sendSystemMessage(TextFormatUtil.parse(
                        "&e[PrivateChest] プライベートチェストは Carry-On で持ち運べません。"
                ));
            }
        }
    }

    /**
     * 破壊時: 設置者本人以外は破壊不可。本人破壊時は保護を解除し、プライベートチェストアイテムを返す。
     */
    public static void onBlockBreak(BlockEvent.BreakEvent event) {
        if (!isEnabled() || event.getLevel().isClientSide() || !(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        BlockPos pos = event.getPos();
        BlockState state = level.getBlockState(pos);
        if (!isChestBlock(state)) {
            return;
        }
        String dim = level.dimension().location().toString();
        StateStore store = StateStore.getInstance();
        StateStore.PrivateChestEntry entry = store.getPrivateChest(dim, pos);
        if (entry == null) {
            // ラージチェストの相方が保護対象で、こちら側が未登録だった場合もチェック
            StateStore.PrivateChestEntry partner = findPartnerEntry(level, dim, pos, state);
            if (partner != null && !event.getPlayer().getUUID().toString().equals(partner.ownerUuid)) {
                event.setCanceled(true);
                event.getPlayer().sendSystemMessage(TextFormatUtil.parse(
                        "&c[PrivateChest] このチェストは &e" + partner.ownerName + " &c専用のため破壊できません。"
                ));
            }
            return;
        }

        if (!(event.getPlayer() instanceof ServerPlayer player) || !player.getUUID().toString().equals(entry.ownerUuid)) {
            event.setCanceled(true);
            event.getPlayer().sendSystemMessage(TextFormatUtil.parse(
                    "&c[PrivateChest] このチェストは &e" + entry.ownerName + " &c専用のため破壊できません。"
            ));
            return;
        }

        // 本人が破壊: 保護解除し、サバイバル時はドロップをプライベートチェストアイテムに差し替え
        store.removePrivateChest(dim, pos);
        if (!player.isCreative()) {
            event.setCanceled(true);
            if (level.getBlockEntity(pos) instanceof net.minecraft.world.Container container) {
                net.minecraft.world.Containers.dropContents(level, pos, container);
            }
            level.removeBlock(pos, false);
            ItemStack dropStack = convertToPrivateChestItem(new ItemStack(state.getBlock().asItem(), 1));
            ItemEntity drop = new ItemEntity(
                    level,
                    pos.getX() + 0.5,
                    pos.getY() + 0.5,
                    pos.getZ() + 0.5,
                    dropStack
            );
            level.addFreshEntity(drop);
        }
        int remain = store.countPrivateChestsByOwner(player.getUUID());
        player.sendSystemMessage(TextFormatUtil.parse(String.format(
                "&6[PrivateChest] &eプライベートチェストを回収しました（残り使用枠: &b%d / %d枠&e）。",
                remain, getMaxSlots()
        )));
    }

    /**
     * 爆発による破壊を完全防止する。
     */
    public static void onExplosionDetonate(ExplosionEvent.Detonate event) {
        if (!isEnabled() || event.getLevel().isClientSide()) {
            return;
        }
        String dim = event.getLevel().dimension().location().toString();
        StateStore store = StateStore.getInstance();
        Iterator<BlockPos> it = event.getAffectedBlocks().iterator();
        while (it.hasNext()) {
            BlockPos p = it.next();
            if (store.getPrivateChest(dim, p) != null) {
                it.remove();
            }
        }
    }

    public static boolean adminRemoveAt(CommandSourceStack source, BlockPos pos) {
        String dim = source.getLevel().dimension().location().toString();
        StateStore.PrivateChestEntry removed = StateStore.getInstance().removePrivateChest(dim, pos);
        if (removed == null) {
            source.sendFailure(TextFormatUtil.parse("&c[PrivateChest] 指定座標に保護されたプライベートチェストはありません。"));
            return false;
        }
        source.sendSuccess(() -> TextFormatUtil.parse(String.format(
                "&6[PrivateChest] &e(%d, %d, %d) の保護（所有者: %s）を管理者権限で解除しました。",
                pos.getX(), pos.getY(), pos.getZ(), removed.ownerName
        )), true);
        return true;
    }

    private static StateStore.PrivateChestEntry resolveChestEntry(Level level, String dim, BlockPos pos, BlockState state) {
        StateStore.PrivateChestEntry direct = StateStore.getInstance().getPrivateChest(dim, pos);
        if (direct != null) {
            return direct;
        }
        return findPartnerEntry(level, dim, pos, state);
    }

    private static StateStore.PrivateChestEntry findPartnerEntry(Level level, String dim, BlockPos pos, BlockState state) {
        if (!state.hasProperty(ChestBlock.TYPE)) {
            return null;
        }
        ChestType type = state.getValue(ChestBlock.TYPE);
        if (type == ChestType.SINGLE) {
            return null;
        }
        Direction connectedDir = ChestBlock.getConnectedDirection(state);
        BlockPos partnerPos = pos.relative(connectedDir);
        return StateStore.getInstance().getPrivateChest(dim, partnerPos);
    }
}
