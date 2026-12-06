package com.namatsuri.discordlink.start.boss;

import com.namatsuri.discordlink.config.StateStore;
import com.namatsuri.discordlink.util.TextFormatUtil;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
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
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;

import java.util.ArrayList;
import java.util.List;

/**
 * ボスプリセットごとの報酬アイテム一覧を実物アイテムの出し入れで編集するチェストGUI (27枠 + 操作バー9枠)。
 */
public final class BossRewardEditMenu extends ChestMenu {
    public static final int REWARD_SLOTS = 27;
    private static final int SLOT_CLEAR_ALL = 29;
    private static final int SLOT_SAVE_BACK = 31;
    private static final int SLOT_INFO = 33;

    private final ServerPlayer viewer;
    private final String presetId;
    private final SimpleContainer menuContainer;
    private boolean saved = false;

    private BossRewardEditMenu(int containerId, Inventory playerInventory, ServerPlayer viewer, String presetId, SimpleContainer container) {
        super(MenuType.GENERIC_9x4, containerId, playerInventory, container, 4);
        this.viewer = viewer;
        this.presetId = presetId;
        this.menuContainer = container;

        // 下段の操作バー (スロット 27〜35) へのアイテム配置・取り出しをブロック
        for (int i = REWARD_SLOTS; i < 36; i++) {
            Slot orig = this.slots.get(i);
            Slot locked = new Slot(orig.container, orig.getContainerSlot(), orig.x, orig.y) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return false;
                }

                @Override
                public boolean mayPickup(Player p) {
                    return false;
                }
            };
            locked.index = orig.index;
            this.slots.set(i, locked);
        }

        populateItems();
    }

    public static void open(ServerPlayer player) {
        if (player == null || player.getServer() == null) {
            return;
        }
        if (!player.hasPermissions(2)) {
            player.sendSystemMessage(TextFormatUtil.parse("&c[BossConfig] このUIは管理者(OP)のみ使用できます。"));
            return;
        }
        String activeId = StateStore.getInstance().getActiveBossPresetId();
        Component title = TextFormatUtil.parse("&4&lボス報酬アイテム設定 &7[" + activeId + "]");
        player.openMenu(new SimpleMenuProvider(
                (containerId, inv, p) -> new BossRewardEditMenu(containerId, inv, player, activeId, new SimpleContainer(36)),
                title
        ));
    }

    private void populateItems() {
        StateStore.BossEventPreset preset = StateStore.getInstance().getBossPreset(presetId);
        if (preset != null && viewer.getServer() != null) {
            HolderLookup.Provider registries = viewer.getServer().registryAccess();
            List<ItemStack> loaded = deserializeItems(registries, preset.rewardItemSnbtList);
            for (int i = 0; i < Math.min(REWARD_SLOTS, loaded.size()); i++) {
                menuContainer.setItem(i, loaded.get(i));
            }
        }

        ItemStack filler = createButton(Items.BLACK_STAINED_GLASS_PANE, "&8 ", List.of());
        for (int i = REWARD_SLOTS; i < 36; i++) {
            menuContainer.setItem(i, filler.copy());
        }

        menuContainer.setItem(SLOT_CLEAR_ALL, createButton(
                Items.BARRIER,
                "&c&l全報酬スロットをクリア",
                List.of("&7Shift+クリックで上3段の登録アイテムを空にします")
        ));
        menuContainer.setItem(SLOT_SAVE_BACK, createButton(
                Items.EMERALD_BLOCK,
                "&a&l保存してボス戦設定へ戻る",
                List.of(
                        "&7上3段 (27枠) に置いたアイテムが",
                        "&7エンチャント・MODデータ込みで保存されます。",
                        "&e※そのままメニューを閉じても自動保存されます"
                )
        ));
        menuContainer.setItem(SLOT_INFO, createButton(
                Items.BOOK,
                "&6&l使い方",
                List.of(
                        "&f上の27スロットに配布したい報酬アイテムを",
                        "&f手持ちから自由に出し入れしてください。"
                )
        ));
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (index >= REWARD_SLOTS && index < 36) {
            return ItemStack.EMPTY;
        }
        Slot slot = this.slots.get(index);
        if (slot == null || !slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stackInSlot = slot.getItem();
        ItemStack copy = stackInSlot.copy();
        if (index < REWARD_SLOTS) {
            if (!this.moveItemStackTo(stackInSlot, 36, this.slots.size(), true)) {
                return ItemStack.EMPTY;
            }
        } else {
            if (!this.moveItemStackTo(stackInSlot, 0, REWARD_SLOTS, false)) {
                return ItemStack.EMPTY;
            }
        }
        if (stackInSlot.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return copy;
    }

    @Override
    public void clicked(int slotId, int button, ClickType clickType, Player player) {
        if (slotId >= REWARD_SLOTS && slotId < 36) {
            if (slotId == SLOT_SAVE_BACK && (clickType == ClickType.PICKUP || clickType == ClickType.QUICK_MOVE)) {
                viewer.playNotifySound(SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.MASTER, 0.7f, 1.0f);
                saveRewardItems();
                BossConfigChestMenu.open(viewer);
            } else if (slotId == SLOT_CLEAR_ALL && clickType == ClickType.QUICK_MOVE) {
                viewer.playNotifySound(SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.MASTER, 0.7f, 0.9f);
                for (int i = 0; i < REWARD_SLOTS; i++) {
                    menuContainer.setItem(i, ItemStack.EMPTY);
                }
            }
            broadcastFullState();
            return;
        }
        super.clicked(slotId, button, clickType, player);
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        if (!saved) {
            saveRewardItems();
        }
    }

    private void saveRewardItems() {
        saved = true;
        if (viewer.getServer() == null) {
            return;
        }
        StateStore store = StateStore.getInstance();
        StateStore.BossEventPreset preset = store.getBossPreset(presetId);
        if (preset == null) {
            preset = store.getActiveBossPreset();
        }
        HolderLookup.Provider registries = viewer.getServer().registryAccess();
        List<ItemStack> items = new ArrayList<>();
        for (int i = 0; i < REWARD_SLOTS; i++) {
            ItemStack st = menuContainer.getItem(i);
            if (st != null && !st.isEmpty()) {
                items.add(st.copy());
            }
        }
        preset.rewardItemSnbtList = serializeItems(registries, items);
        store.saveBossPreset(preset);
        viewer.sendSystemMessage(TextFormatUtil.parse(String.format(
                "&a[BossConfig] プリセット「&e%s&a」の報酬アイテムを保存しました（登録枠: &e%d個&a）。",
                preset.id, preset.rewardItemSnbtList.size()
        )));
    }

    public static List<String> serializeItems(HolderLookup.Provider registries, List<ItemStack> stacks) {
        List<String> out = new ArrayList<>();
        if (stacks == null) {
            return out;
        }
        for (ItemStack stack : stacks) {
            if (stack == null || stack.isEmpty()) {
                continue;
            }
            try {
                Tag saved = stack.save(registries);
                if (saved != null) {
                    out.add(saved.toString());
                }
            } catch (Exception ignored) {
            }
        }
        return out;
    }

    public static List<ItemStack> deserializeItems(HolderLookup.Provider registries, List<String> snbtList) {
        List<ItemStack> out = new ArrayList<>();
        if (snbtList == null || snbtList.isEmpty()) {
            return out;
        }
        for (String snbt : snbtList) {
            if (snbt == null || snbt.isBlank()) {
                continue;
            }
            try {
                CompoundTag tag = TagParser.parseTag(snbt);
                ItemStack stack = ItemStack.parseOptional(registries, tag);
                if (!stack.isEmpty()) {
                    out.add(stack);
                }
            } catch (Exception ignored) {
            }
        }
        return out;
    }

    private static ItemStack createButton(net.minecraft.world.item.Item item, String name, List<String> loreLines) {
        ItemStack stack = new ItemStack(item);
        stack.set(DataComponents.CUSTOM_NAME, TextFormatUtil.parse(name).withStyle(s -> s.withItalic(false)));
        if (!loreLines.isEmpty()) {
            List<Component> lore = loreLines.stream()
                    .<Component>map(line -> TextFormatUtil.parse(line).withStyle(s -> s.withItalic(false)))
                    .toList();
            stack.set(DataComponents.LORE, new ItemLore(lore));
        }
        return stack;
    }
}
