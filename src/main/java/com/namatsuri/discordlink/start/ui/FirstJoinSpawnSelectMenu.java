package com.namatsuri.discordlink.start.ui;

import com.namatsuri.discordlink.config.StateStore;
import com.namatsuri.discordlink.home.HomeManager;
import com.namatsuri.discordlink.start.EventStartManager;
import com.namatsuri.discordlink.util.TextFormatUtil;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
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
 * サーバー初参加プレイヤーがゲーム進行中に入室／再開した際、
 * 「ランダムテレポート」か「主拠点へテレポート」かを選択するチェストGUI。
 */
public final class FirstJoinSpawnSelectMenu extends ChestMenu {
    private static final int SLOT_RANDOM_TP = 11;
    private static final int SLOT_INFO = 13;
    private static final int SLOT_MAIN_HOME = 15;

    private final ServerPlayer viewer;
    private boolean choiceMade = false;

    private FirstJoinSpawnSelectMenu(int containerId, Inventory playerInventory, ServerPlayer viewer, SimpleContainer container) {
        super(MenuType.GENERIC_9x3, containerId, playerInventory, container, 3);
        this.viewer = viewer;
        populateItems(container);
    }

    public static void open(ServerPlayer player) {
        if (player == null) {
            return;
        }
        Component title = TextFormatUtil.parse("&6&lスタート地点を選択");
        player.openMenu(new SimpleMenuProvider(
                (containerId, playerInventory, p) -> new FirstJoinSpawnSelectMenu(containerId, playerInventory, player, new SimpleContainer(27)),
                title
        ));
    }

    private void populateItems(SimpleContainer container) {
        ItemStack filler = createButton(Items.GRAY_STAINED_GLASS_PANE, "&8 ", List.of(), false);
        for (int i = 0; i < 27; i++) {
            container.setItem(i, filler.copy());
        }

        container.setItem(SLOT_RANDOM_TP, createButton(
                Items.ENDER_PEARL,
                "&a&lランダムテレポートで開始",
                List.of(
                        "&7フィールド内のランダムな安全地点へ移動し、",
                        "&7ゲーム開始演出とともに冒険を始めます。",
                        "&e▶ クリックでランダムTPして開始"
                ),
                true
        ));

        container.setItem(SLOT_INFO, createButton(
                Items.NETHER_STAR,
                "&6&lようこそ マイクラ交流会へ！",
                List.of(
                        "&f初参加ありがとうございます！",
                        "&f左右のどちらかのスタート方法を選んでください。"
                ),
                false
        ));

        StateStore.HomeEntry mainHome = StateStore.getInstance().getMainHomeEntry();
        if (mainHome != null) {
            container.setItem(SLOT_MAIN_HOME, createButton(
                    Items.RED_BED,
                    "&b&l主拠点「&e" + mainHome.name + "&b&l」へ移動して開始",
                    List.of(
                            "&7ワールド: &b" + HomeManager.formatDimensionName(mainHome.dimension),
                            String.format("&7座標: &f%.1f, %.1f, %.1f", mainHome.x, mainHome.y, mainHome.z),
                            "&7みんなの主拠点に合流してスタートします。",
                            "&e▶ クリックで主拠点へ移動して開始"
                    ),
                    true
            ));
        } else {
            container.setItem(SLOT_MAIN_HOME, createButton(
                    Items.BARRIER,
                    "&7&l主拠点（未設定）",
                    List.of(
                            "&c現在、主拠点が設定されていません。",
                            "&e左の「ランダムテレポート」をお選びください。"
                    ),
                    false
            ));
        }
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public void clicked(int slotId, int button, ClickType clickType, Player player) {
        if (slotId >= 0 && slotId < 27 && (clickType == ClickType.PICKUP || clickType == ClickType.QUICK_MOVE)) {
            handleClick(slotId);
        }
        broadcastFullState();
    }

    private void handleClick(int slotId) {
        if (slotId == SLOT_RANDOM_TP) {
            viewer.playNotifySound(SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.MASTER, 0.7f, 1.0f);
            choiceMade = true;
            viewer.closeContainer();
            if (!EventStartManager.getInstance().executeFirstJoinRandomStart(viewer.getServer(), viewer)) {
                sendReopenPrompt();
            }
            return;
        }
        if (slotId == SLOT_MAIN_HOME) {
            StateStore.HomeEntry mainHome = StateStore.getInstance().getMainHomeEntry();
            if (mainHome == null) {
                viewer.playNotifySound(SoundEvents.VILLAGER_NO, SoundSource.MASTER, 0.8f, 1.0f);
                viewer.sendSystemMessage(TextFormatUtil.parse("&c[Event] 主拠点が未設定のため、ランダムテレポートをお選びください。"));
                return;
            }
            viewer.playNotifySound(SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.MASTER, 0.7f, 1.0f);
            choiceMade = true;
            viewer.closeContainer();
            if (!EventStartManager.getInstance().executeFirstJoinMainHomeStart(viewer.getServer(), viewer)) {
                sendReopenPrompt();
            }
        }
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        if (!choiceMade && StateStore.getInstance().isPendingFirstJoinStart(viewer.getUUID())) {
            sendReopenPrompt();
        }
    }

    private void sendReopenPrompt() {
        Component reopenBtn = Component.literal("▶ [ここをクリックしてスタート地点選択メニューを再表示]")
                .withStyle(s -> s
                        .withColor(ChatFormatting.YELLOW)
                        .withBold(true)
                        .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/event start-select"))
                        .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal("クリックでスタート地点選択画面を開きます"))));
        viewer.sendSystemMessage(reopenBtn);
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
