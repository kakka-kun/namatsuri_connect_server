package com.namatsuri.discordlink.start.ui;

import com.namatsuri.discordlink.bridge.DiscordBridgeManager;
import com.namatsuri.discordlink.config.DiscordLinkConfig;
import com.namatsuri.discordlink.network.ServerVisualBridge;
import com.namatsuri.discordlink.start.EventStartManager;
import com.namatsuri.discordlink.start.PlayerModeManager;
import com.namatsuri.discordlink.start.boss.BossConfigChestMenu;
import com.namatsuri.discordlink.start.wand.TpWandHandler;
import com.namatsuri.discordlink.start.wand.TpWandItem;
import com.namatsuri.discordlink.tab.ServerPerformanceTracker;
import com.namatsuri.discordlink.tab.TabListManager;
import com.namatsuri.discordlink.util.TextFormatUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;

import java.util.List;

/**
 * サーバー側のみで動作する補助チェストUI (/event menu)。
 * アイテムの持ち出しや移動を完全に禁止し、クリックでサーバー側アクションを実行します。
 */
public final class MeetupChestMenu extends ChestMenu {
    private static final int SLOT_EVENT_STATUS = 10;
    private static final int SLOT_GUIDE = 12;
    private static final int SLOT_PLAYER_STATUS = 14;
    private static final int SLOT_MODE_SELECT = 16;
    private static final int SLOT_ADMIN_WAND = 20;
    private static final int SLOT_ADMIN_RESUME_HUD = 21;
    private static final int SLOT_ADMIN_TOGGLE_START = 22;
    private static final int SLOT_ADMIN_BOSS_CONFIG = 23;
    private static final int SLOT_ADMIN_RELOAD = 24;
    private static final int SLOT_ADMIN_ALL_SETTINGS = 25;

    private final ServerPlayer viewer;

    private MeetupChestMenu(int containerId, Inventory playerInventory, ServerPlayer viewer, SimpleContainer container) {
        super(MenuType.GENERIC_9x3, containerId, playerInventory, container, 3);
        this.viewer = viewer;
        populateItems(container);
    }

    public static void open(ServerPlayer player) {
        if (player == null) {
            return;
        }
        Component title = TextFormatUtil.parse(DiscordLinkConfig.INSTANCE.startChestMenuTitle.get());
        player.openMenu(new SimpleMenuProvider(
                (containerId, playerInventory, p) -> new MeetupChestMenu(containerId, playerInventory, player, new SimpleContainer(27)),
                title
        ));
    }

    private void populateItems(SimpleContainer container) {
        ItemStack filler = createButton(Items.GRAY_STAINED_GLASS_PANE, "&8 ", List.of());
        for (int i = 0; i < 27; i++) {
            container.setItem(i, filler.copy());
        }

        boolean hudActive = EventStartManager.getInstance().isEventActive();
        boolean inProgress = EventStartManager.getInstance().isGameInProgress();
        MinecraftServer server = viewer.getServer();
        int online = server != null ? server.getPlayerCount() : 0;
        int max = server != null ? server.getMaxPlayers() : 0;

        container.setItem(SLOT_EVENT_STATUS, createButton(
                Items.NETHER_STAR,
                "&6&l交流会ステータス",
                List.of(
                        "&f状態: " + EventStartManager.getInstance().getStatusDisplayName(),
                        "&f参加人数: &e" + online + " / " + max,
                        "&7クリックで詳細をチャットに表示"
                )
        ));

        container.setItem(SLOT_GUIDE, createButton(
                Items.BOOK,
                "&c&l交流会ルール（禁止行為）",
                List.of(
                        "&f• &e『荒らし・窃盗・暴言等』",
                        "&f• &e『個人情報の詮索・外部公開』",
                        "&f• &e『無許可のPvP』",
                        "&f• &e『グリッチやバグによる行為』",
                        "&f• &e『マウント取り、指示厨、ストーカー等』",
                        "&a▶ クリックしてチャットに表示"
                )
        ));

        container.setItem(SLOT_PLAYER_STATUS, createButton(
                Items.COMPASS,
                "&b&lあなたの情報",
                List.of(
                        "&fPing: &a" + viewer.connection.latency() + "ms",
                        "&fビジュアルMOD: " + (ServerVisualBridge.hasVisualClient(viewer) ? "&a導入済み" : "&7未導入(バニラ)"),
                        "&7クリックで現在座標とTPSを表示"
                )
        ));

        boolean isRecording = PlayerModeManager.getInstance().isRecordingMode(viewer);
        container.setItem(SLOT_MODE_SELECT, createButton(
                Items.SPYGLASS,
                "&d&l参加モード切替",
                List.of(
                        "&f現在: " + (isRecording ? "&b撮影モード (HUD非表示)" : "&a参加者モード (HUD表示)"),
                        "&a▶ クリックしてモード選択画面を開く"
                )
        ));

        if (viewer.hasPermissions(2)) {
            container.setItem(SLOT_ADMIN_WAND, createButton(
                    Items.GOLDEN_AXE,
                    "&6&l[運営] TP範囲指定ワンドを入手",
                    List.of("&7Pos1/Pos2 指定用の専用金の斧を受け取ります")
            ));

            container.setItem(SLOT_ADMIN_RESUME_HUD, createButton(
                    Items.ENDER_EYE,
                    hudActive ? "&e&l[運営] HUDを全体非表示 (/event pause)" : "&b&l[運営] 再開・HUDを全体表示 (/event resume)",
                    List.of("&7TP等は行わず、HUDの全体表示/非表示のみを切り替えます")
            ));

            container.setItem(SLOT_ADMIN_TOGGLE_START, createButton(
                    inProgress ? Items.REDSTONE_BLOCK : Items.EMERALD_BLOCK,
                    inProgress ? "&c&l[運営] ゲームを終了 (/event stop)" : "&a&l[運営] ゲーム開始 (/event start)",
                    List.of(inProgress ? "&7クリックでゲームを終了します" : "&7クリックで全員にタイトル表示＆ランダムTPします")
            ));

            container.setItem(SLOT_ADMIN_BOSS_CONFIG, createButton(
                    Items.WITHER_SKELETON_SKULL,
                    "&4&l[運営] ボス戦設定 (/event boss-config)",
                    List.of("&7ボス部屋の扉・TP場所・BossBar・プリセットを設定します")
            ));

            container.setItem(SLOT_ADMIN_RELOAD, createButton(
                    Items.CLOCK,
                    "&e&l[運営] 設定リロード (/event reload)",
                    List.of("&7TOML設定を再読み込みして即時反映します")
            ));

            container.setItem(SLOT_ADMIN_ALL_SETTINGS, createButton(
                    Items.COMPARATOR,
                    "&6&l[運営] 全機能・TOML設定メニュー",
                    List.of("&7namatsuri_discord-common.toml の全項目と", "&7スポーン・RTP・中間地点をGUIで設定します")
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
            handleButtonClick(slotId);
        }
        broadcastFullState();
    }

    private void handleButtonClick(int slotId) {
        MinecraftServer server = viewer.getServer();
        switch (slotId) {
            case SLOT_EVENT_STATUS -> {
                viewer.playNotifySound(SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.MASTER, 0.7f, 1.0f);
                viewer.sendSystemMessage(TextFormatUtil.parse(
                        "&6[Event] &f状態: " + EventStartManager.getInstance().getStatusDisplayName()
                ));
            }
            case SLOT_GUIDE -> {
                viewer.playNotifySound(SoundEvents.BOOK_PAGE_TURN, SoundSource.MASTER, 0.9f, 1.0f);
                for (String line : DiscordLinkConfig.INSTANCE.startChestMenuGuideLines.get()) {
                    viewer.sendSystemMessage(TextFormatUtil.parse(line));
                }
            }
            case SLOT_PLAYER_STATUS -> {
                viewer.playNotifySound(SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.MASTER, 0.7f, 1.0f);
                double tps = server != null ? ServerPerformanceTracker.getTps(server) : 20.0;
                viewer.sendSystemMessage(TextFormatUtil.parse(String.format(
                        "&b[情報] &f座標: &e(%.1f, %.1f, %.1f) &7| &fPing: &a%dms &7| &fTPS: &b%.1f",
                        viewer.getX(), viewer.getY(), viewer.getZ(), viewer.connection.latency(), tps
                )));
            }
            case SLOT_MODE_SELECT -> {
                viewer.playNotifySound(SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.MASTER, 0.7f, 1.0f);
                RecordingModeSelectMenu.open(viewer);
            }
            case SLOT_ADMIN_WAND -> {
                if (viewer.hasPermissions(2)) {
                    viewer.playNotifySound(SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.MASTER, 0.7f, 1.0f);
                    ItemStack wand = TpWandItem.createWand();
                    if (!viewer.getInventory().add(wand)) {
                        viewer.drop(wand, false);
                    }
                    viewer.sendSystemMessage(TextFormatUtil.parse("&6[Event] &aTP範囲指定ワンド（金の斧）を付与しました。"));
                    TpWandHandler.sendAreaSummary(viewer);
                }
            }
            case SLOT_ADMIN_RESUME_HUD -> {
                if (viewer.hasPermissions(2) && server != null) {
                    viewer.playNotifySound(SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.MASTER, 0.7f, 1.0f);
                    viewer.closeContainer();
                    EventStartManager.getInstance().toggleGlobalHud(server, viewer.createCommandSourceStack());
                }
            }
            case SLOT_ADMIN_TOGGLE_START -> {
                if (viewer.hasPermissions(2) && server != null) {
                    viewer.playNotifySound(SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.MASTER, 0.7f, 1.0f);
                    if (EventStartManager.getInstance().isGameInProgress()) {
                        EventStartManager.getInstance().stopEvent(server);
                        viewer.sendSystemMessage(TextFormatUtil.parse("&6[Event] &eゲームを終了しました。"));
                    } else {
                        viewer.closeContainer();
                        EventStartManager.getInstance().executeStart(server, server.getPlayerList().getPlayers(), viewer);
                    }
                }
            }
            case SLOT_ADMIN_BOSS_CONFIG -> {
                if (viewer.hasPermissions(2)) {
                    viewer.playNotifySound(SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.MASTER, 0.7f, 1.0f);
                    BossConfigChestMenu.open(viewer);
                }
            }
            case SLOT_ADMIN_RELOAD -> {
                if (viewer.hasPermissions(2)) {
                    viewer.playNotifySound(SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.MASTER, 0.7f, 1.0f);
                    DiscordBridgeManager.getInstance().onConfigReloaded();
                    EventStartManager.getInstance().onConfigReloaded();
                    TabListManager.getInstance().onConfigReloaded();
                    viewer.sendSystemMessage(TextFormatUtil.parse("&6[Event] &a設定を再読み込みしました。"));
                }
            }
            case SLOT_ADMIN_ALL_SETTINGS -> {
                if (viewer.hasPermissions(2)) {
                    viewer.playNotifySound(SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.MASTER, 0.7f, 1.0f);
                    AdminSettingsChestMenu.open(viewer, AdminSettingsChestMenu.Category.HOME);
                }
            }
            default -> {
            }
        }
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
