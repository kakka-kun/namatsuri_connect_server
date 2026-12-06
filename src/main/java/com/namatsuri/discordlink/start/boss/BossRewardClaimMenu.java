package com.namatsuri.discordlink.start.boss;

import com.namatsuri.discordlink.config.StateStore;
import com.namatsuri.discordlink.util.TextFormatUtil;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * インベントリ満杯等で直接渡せなかったボス報酬を受け取るためのプレイヤー専用ボックス (/event reward)。
 * 取り出し専用であり、すべて受け取るとそのボックスは即座にロック・破棄され二度と開けなくなる。
 */
public final class BossRewardClaimMenu extends ChestMenu {
    private static final int BOX_SLOTS = 27;
    private static final Set<UUID> OPEN_PLAYERS = ConcurrentHashMap.newKeySet();

    private final ServerPlayer viewer;
    private final SimpleContainer boxContainer;
    private final List<String> extraRemainder;
    private boolean finalized = false;

    private BossRewardClaimMenu(int containerId, Inventory playerInventory, ServerPlayer viewer, SimpleContainer container, List<String> extraRemainder) {
        super(MenuType.GENERIC_9x3, containerId, playerInventory, container, 3);
        this.viewer = viewer;
        this.boxContainer = container;
        this.extraRemainder = extraRemainder != null ? List.copyOf(extraRemainder) : List.of();

        // 受け取り専用: プレイヤーからボックス側へのアイテム挿入を禁止
        for (int i = 0; i < BOX_SLOTS; i++) {
            Slot orig = this.slots.get(i);
            Slot extractOnly = new Slot(orig.container, orig.getContainerSlot(), orig.x, orig.y) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return false;
                }
            };
            extractOnly.index = orig.index;
            this.slots.set(i, extractOnly);
        }
    }

    public static boolean open(ServerPlayer player) {
        if (player == null || player.getServer() == null) {
            return false;
        }
        UUID uuid = player.getUUID();
        if (OPEN_PLAYERS.contains(uuid)) {
            return false;
        }
        StateStore store = StateStore.getInstance();
        StateStore.PlayerRewardBox box = store.getPlayerRewardBox(uuid);
        if (box == null) {
            player.sendSystemMessage(TextFormatUtil.parse("&c[BossReward] 現在受け取り可能なボス報酬ボックスはありません。"));
            return false;
        }
        if (box.claimed || box.itemSnbtList.isEmpty()) {
            player.sendSystemMessage(TextFormatUtil.parse("&c[BossReward] 今回のボス報酬ボックスはすでに受け取り済みのため開けません。"));
            return false;
        }

        HolderLookup.Provider registries = player.getServer().registryAccess();
        List<ItemStack> stacks = BossRewardEditMenu.deserializeItems(registries, box.itemSnbtList);
        if (stacks.isEmpty()) {
            store.updatePlayerRewardBoxItems(uuid, List.of());
            player.sendSystemMessage(TextFormatUtil.parse("&c[BossReward] 今回のボス報酬ボックスはすでに受け取り済みのため開けません。"));
            return false;
        }

        SimpleContainer container = new SimpleContainer(BOX_SLOTS);
        List<String> extraOverflow = new ArrayList<>();
        for (int i = 0; i < stacks.size(); i++) {
            if (i < BOX_SLOTS) {
                container.setItem(i, stacks.get(i));
            } else {
                extraOverflow.addAll(BossRewardEditMenu.serializeItems(registries, List.of(stacks.get(i))));
            }
        }
        // 27枠を超過している分があれば予備として退避しつつ、開いた分を反映
        final List<String> hiddenRemainder = extraOverflow;

        OPEN_PLAYERS.add(uuid);
        Component title = TextFormatUtil.parse("&6&lボス報酬 受け取りボックス");
        player.openMenu(new SimpleMenuProvider(
                (containerId, inv, p) -> new BossRewardClaimMenu(containerId, inv, player, container, hiddenRemainder),
                title
        ));
        player.playNotifySound(SoundEvents.CHEST_OPEN, SoundSource.MASTER, 0.8f, 1.0f);
        return true;
    }

    private List<String> getExtraRemainder() {
        return extraRemainder;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (index >= BOX_SLOTS) {
            // プレイヤーインベントリから報酬ボックスへのShift移動は不可
            return ItemStack.EMPTY;
        }
        Slot slot = this.slots.get(index);
        if (slot == null || !slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stackInSlot = slot.getItem();
        ItemStack copy = stackInSlot.copy();
        if (!this.moveItemStackTo(stackInSlot, BOX_SLOTS, this.slots.size(), true)) {
            return ItemStack.EMPTY;
        }
        if (stackInSlot.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        checkAutoCloseIfAllClaimed();
        return copy;
    }

    @Override
    public void clicked(int slotId, int button, ClickType clickType, Player player) {
        super.clicked(slotId, button, clickType, player);
        checkAutoCloseIfAllClaimed();
    }

    private void checkAutoCloseIfAllClaimed() {
        if (finalized) {
            return;
        }
        // カーソル上にアイテムを掴んでいる最中はまだ閉じない
        if (!getCarried().isEmpty()) {
            return;
        }
        for (int i = 0; i < BOX_SLOTS; i++) {
            if (!boxContainer.getItem(i).isEmpty()) {
                return;
            }
        }
        if (getExtraRemainder().isEmpty()) {
            syncAndFinalize();
            viewer.closeContainer();
        }
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        OPEN_PLAYERS.remove(viewer.getUUID());
        if (!finalized) {
            syncAndFinalize();
        }
    }

    private void syncAndFinalize() {
        finalized = true;
        if (viewer.getServer() == null) {
            return;
        }
        HolderLookup.Provider registries = viewer.getServer().registryAccess();
        List<ItemStack> remainingItems = new ArrayList<>();
        for (int i = 0; i < BOX_SLOTS; i++) {
            ItemStack st = boxContainer.getItem(i);
            if (st != null && !st.isEmpty()) {
                remainingItems.add(st.copy());
            }
        }
        List<String> serialized = new ArrayList<>(BossRewardEditMenu.serializeItems(registries, remainingItems));
        serialized.addAll(getExtraRemainder());

        StateStore.getInstance().updatePlayerRewardBoxItems(viewer.getUUID(), serialized);
        if (serialized.isEmpty()) {
            viewer.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.MASTER, 0.8f, 1.15f);
            viewer.sendSystemMessage(TextFormatUtil.parse("&6[BossReward] &aすべてのボス報酬を受け取りました！（このボックスは閉じられ、二度と開けません）"));
        } else {
            viewer.sendSystemMessage(TextFormatUtil.parse(String.format(
                    "&e[BossReward] 未受け取りの報酬が残り &b%d枠 &eあります。空きを作って再度 &6/event reward &eで受け取れます。",
                    serialized.size()
            )));
        }
    }
}
