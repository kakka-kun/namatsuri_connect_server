package com.namatsuri.discordlink.start.boss;

import com.namatsuri.discordlink.config.StateStore;
import com.namatsuri.discordlink.util.TextFormatUtil;
import net.minecraft.core.component.DataComponents;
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
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;

import java.util.ArrayList;
import java.util.List;

/**
 * ボス戦設定のプリセット選択・作成・複製・削除を行うチェストGUI。
 */
public final class BossPresetSelectMenu extends ChestMenu {
    private static final int SLOT_CREATE_NEW = 19;
    private static final int SLOT_COPY_CURRENT = 21;
    private static final int SLOT_BACK = 25;

    private final ServerPlayer viewer;
    private final List<StateStore.BossEventPreset> presets;

    private BossPresetSelectMenu(
            int containerId,
            Inventory playerInventory,
            ServerPlayer viewer,
            SimpleContainer container,
            List<StateStore.BossEventPreset> presets
    ) {
        super(MenuType.GENERIC_9x3, containerId, playerInventory, container, 3);
        this.viewer = viewer;
        this.presets = presets;
        populateItems(container);
    }

    public static void open(ServerPlayer player) {
        if (player == null || !player.hasPermissions(2)) {
            return;
        }
        List<StateStore.BossEventPreset> list = new ArrayList<>(StateStore.getInstance().getBossPresets().values());
        Component title = TextFormatUtil.parse("&4&lボス設定プリセット選択");
        player.openMenu(new SimpleMenuProvider(
                (containerId, playerInventory, p) -> new BossPresetSelectMenu(
                        containerId, playerInventory, player, new SimpleContainer(27), list
                ),
                title
        ));
    }

    private void populateItems(SimpleContainer container) {
        ItemStack filler = createButton(Items.GRAY_STAINED_GLASS_PANE, "&8 ", List.of());
        for (int i = 0; i < 27; i++) {
            container.setItem(i, filler.copy());
        }

        String activeId = StateStore.getInstance().getActiveBossPresetId();
        int maxDisplay = Math.min(18, presets.size());
        for (int i = 0; i < maxDisplay; i++) {
            StateStore.BossEventPreset p = presets.get(i);
            boolean active = p.id.equals(activeId);
            ItemStack item = createButton(
                    active ? Items.ENCHANTED_BOOK : Items.BOOK,
                    (active ? "&a&l[選択中] " : "&e&l") + p.id,
                    List.of(
                            "&fボス名: " + p.bossNameTitle,
                            "&f座標: &b" + String.format("%.1f, %.1f, %.1f", p.arenaX, p.arenaY, p.arenaZ),
                            "&a▶ 左クリックで切り替え",
                            presets.size() > 1 ? "&c▶ Shift+右クリックで削除" : "&7(最後の1件は削除不可)"
                    )
            );
            if (active) {
                item.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
            }
            container.setItem(i, item);
        }

        container.setItem(SLOT_CREATE_NEW, createButton(
                Items.EMERALD,
                "&a&l新規プリセット作成",
                List.of("&7初期値から新しいプリセットを作成します")
        ));
        container.setItem(SLOT_COPY_CURRENT, createButton(
                Items.PAPER,
                "&b&l現在のプリセットを複製",
                List.of("&7「" + activeId + "」の設定をコピーして新規作成")
        ));
        container.setItem(SLOT_BACK, createButton(
                Items.ARROW,
                "&e&l◀ ボス設定画面へ戻る",
                List.of()
        ));
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public void clicked(int slotId, int button, ClickType clickType, Player player) {
        if (slotId >= 0 && slotId < 27 && (clickType == ClickType.PICKUP || clickType == ClickType.QUICK_MOVE)) {
            handleClick(slotId, button, clickType);
        }
        broadcastFullState();
    }

    private void handleClick(int slotId, int button, ClickType clickType) {
        viewer.playNotifySound(SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.MASTER, 0.7f, 1.0f);
        StateStore store = StateStore.getInstance();
        if (slotId >= 0 && slotId < Math.min(18, presets.size())) {
            StateStore.BossEventPreset p = presets.get(slotId);
            if (clickType == ClickType.QUICK_MOVE && button == 1) {
                if (store.deleteBossPreset(p.id)) {
                    viewer.sendSystemMessage(TextFormatUtil.parse("&e[BossConfig] プリセット「" + p.id + "」を削除しました。"));
                } else {
                    viewer.sendSystemMessage(TextFormatUtil.parse("&c[BossConfig] 最後のプリセットは削除できません。"));
                }
                open(viewer);
                return;
            }
            store.selectBossPreset(p.id);
            BossEventManager.getInstance().syncBossBarForAll(viewer.getServer());
            viewer.sendSystemMessage(TextFormatUtil.parse("&a[BossConfig] プリセット「&e" + p.id + "&a」に切り替えました。"));
            BossConfigChestMenu.open(viewer);
            return;
        }
        if (slotId == SLOT_CREATE_NEW) {
            BossConfigInputManager.getInstance().beginInput(viewer, BossConfigInputManager.InputField.NEW_PRESET_NAME);
        } else if (slotId == SLOT_COPY_CURRENT) {
            BossConfigInputManager.getInstance().beginInput(viewer, BossConfigInputManager.InputField.COPY_PRESET_NAME);
        } else if (slotId == SLOT_BACK) {
            BossConfigChestMenu.open(viewer);
        }
    }

    private static ItemStack createButton(Item item, String name, List<String> loreLines) {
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
