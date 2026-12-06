package com.namatsuri.discordlink.start.ui;

import com.namatsuri.discordlink.start.PlayerModeManager;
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

import java.util.List;

/**
 * 入鯖時および /event mode で開く「撮影モード / 参加者モード」選択UI。
 * 現在選択中のモードを明示表示し、いつでも切り替えられます。
 */
public final class RecordingModeSelectMenu extends ChestMenu {
    private static final int SLOT_RECORDING = 11;
    private static final int SLOT_CURRENT_STATUS = 13;
    private static final int SLOT_PARTICIPANT = 15;

    private final ServerPlayer viewer;

    private RecordingModeSelectMenu(int containerId, Inventory playerInventory, ServerPlayer viewer, SimpleContainer container) {
        super(MenuType.GENERIC_9x3, containerId, playerInventory, container, 3);
        this.viewer = viewer;
        populateItems(container);
    }

    public static void open(ServerPlayer player) {
        if (player == null) {
            return;
        }
        boolean isRecording = PlayerModeManager.getInstance().isRecordingMode(player);
        Component title = TextFormatUtil.parse(
                "&6&l参加モード選択 &8| " + (isRecording ? "&b現在: 撮影" : "&a現在: 参加者")
        );
        player.openMenu(new SimpleMenuProvider(
                (containerId, playerInventory, p) -> new RecordingModeSelectMenu(containerId, playerInventory, player, new SimpleContainer(27)),
                title
        ));
    }

    private void populateItems(SimpleContainer container) {
        ItemStack filler = createButton(Items.GRAY_STAINED_GLASS_PANE, "&8 ", List.of(), false);
        for (int i = 0; i < 27; i++) {
            container.setItem(i, filler.copy());
        }

        boolean isRecording = PlayerModeManager.getInstance().isRecordingMode(viewer);

        container.setItem(SLOT_RECORDING, createButton(
                Items.SPYGLASS,
                "&b&l撮影モード（録画・配信用）" + (isRecording ? " &e★選択中" : ""),
                List.of(
                        "&f画面をスッキリ保ちたい方向け",
                        "&7• 右側スコアボード: &c完全非表示",
                        "&7• 上部ボスバー: &c完全非表示",
                        "&7• クライアントHUD: &c完全非表示",
                        isRecording ? "&e★ 現在このモードを選択中です" : "&a▶ クリックして撮影モードに切替"
                ),
                isRecording
        ));

        container.setItem(SLOT_CURRENT_STATUS, createButton(
                Items.COMPASS,
                "&6&l現在の選択状態",
                List.of(
                        "&f現在: " + (isRecording ? "&b撮影モード（スコアボード・ボスバー非表示）" : "&a参加者モード（スコアボード・ボスバー表示）"),
                        "&7/event mode でいつでも切り替え可能です"
                ),
                false
        ));

        container.setItem(SLOT_PARTICIPANT, createButton(
                Items.EMERALD,
                "&a&l参加者モード（通常）" + (!isRecording ? " &e★選択中" : ""),
                List.of(
                        "&f撮影しない通常参加の方向け",
                        "&7• 右側スコアボード: &a表示",
                        "&7• 上部ボスバー: &a表示",
                        !isRecording ? "&e★ 現在このモードを選択中です" : "&a▶ クリックして参加者モードに切替"
                ),
                !isRecording
        ));
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public void clicked(int slotId, int button, ClickType clickType, Player player) {
        if ((clickType == ClickType.PICKUP || clickType == ClickType.QUICK_MOVE) && (slotId == SLOT_RECORDING || slotId == SLOT_PARTICIPANT)) {
            if (slotId == SLOT_RECORDING) {
                PlayerModeManager.getInstance().setMode(viewer, PlayerModeManager.PlayerMode.RECORDING);
                viewer.playNotifySound(SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.MASTER, 0.9f, 1.1f);
                viewer.sendSystemMessage(TextFormatUtil.parse("&b[Event] 撮影モード &fを選択しました（スコアボード・ボスバーを非表示にします）。&7/event mode で変更可能"));
            } else {
                PlayerModeManager.getInstance().setMode(viewer, PlayerModeManager.PlayerMode.PARTICIPANT);
                viewer.playNotifySound(SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.MASTER, 0.9f, 1.1f);
                viewer.sendSystemMessage(TextFormatUtil.parse("&a[Event] 参加者モード &fを選択しました（スコアボード・ボスバーを表示します）。&7/event mode で変更可能"));
            }
            viewer.closeContainer();
            return;
        }
        broadcastFullState();
    }

    private static ItemStack createButton(Item item, String name, List<String> loreLines, boolean glint) {
        ItemStack stack = new ItemStack(item);
        stack.set(DataComponents.CUSTOM_NAME, TextFormatUtil.parse(name).withStyle(s -> s.withItalic(false)));
        if (!loreLines.isEmpty()) {
            List<Component> lore = loreLines.stream()
                    .<Component>map(line -> TextFormatUtil.parse(line).withStyle(s -> s.withItalic(false)))
                    .toList();
            stack.set(DataComponents.LORE, new ItemLore(lore));
        }
        if (glint) {
            stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        }
        return stack;
    }
}
