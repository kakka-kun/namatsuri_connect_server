package com.namatsuri.discordlink.start.boss;

import com.namatsuri.discordlink.config.StateStore;
import com.namatsuri.discordlink.home.HomeManager;
import com.namatsuri.discordlink.start.EventStartManager;
import com.namatsuri.discordlink.util.TextFormatUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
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
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * ボス戦イベント設定 (/event boss-config) のチェストGUI。
 */
public final class BossConfigChestMenu extends ChestMenu {
    private static final List<String> BOSSBAR_COLORS = List.of("RED", "PURPLE", "PINK", "BLUE", "GREEN", "YELLOW", "WHITE");
    private static final List<String> BOSSBAR_OVERLAYS = List.of("PROGRESS", "NOTCHED_6", "NOTCHED_10", "NOTCHED_12", "NOTCHED_20");
    private static final List<String> REWARD_MODES = List.of("ALL_PARTICIPANTS", "LOTTERY_SET", "LOTTERY_PER_ITEM");
    private static final List<String> ARENA_WEATHERS = List.of("KEEP", "CLEAR", "RAIN", "THUNDER");
    private static final long[] ARENA_TIMES = {-1L, 0L, 6000L, 13000L, 18000L};
    private static final int[] DARKNESS_TICKS = {20, 40, 60, 100, 200};
    private static final int[] REMINDER_SECONDS = {0, 30, 60, 120, 180};

    private static final int SLOT_PRESET = 0;
    private static final int SLOT_PREPARE = 1;
    private static final int SLOT_PREPARE_NOW = 2;
    private static final int SLOT_BATTLE_START = 3;
    private static final int SLOT_END = 4;
    private static final int SLOT_GIVE_REWARD = 6;
    private static final int SLOT_RESET = 8;

    private static final int SLOT_TP_HERE = 10;
    private static final int SLOT_TP_TEST = 11;
    private static final int SLOT_DOOR_WAND = 12;
    private static final int SLOT_DOOR_BLOCK = 13;
    private static final int SLOT_DOOR_RESTORE = 14;
    private static final int SLOT_DOOR_EXPLOSION = 15;
    private static final int SLOT_DOOR_LIGHTNING = 16;

    private static final int SLOT_TEXT_WARNING = 19;
    private static final int SLOT_TEXT_BOSS_NAME = 20;
    private static final int SLOT_TEXT_SUBTITLE = 21;
    private static final int SLOT_TEXT_PREP_STATUS = 22;
    private static final int SLOT_TEXT_BATTLE_STATUS = 23;
    private static final int SLOT_TEXT_WAIT_BAR = 24;
    private static final int SLOT_TEXT_BATTLE_BAR = 25;

    private static final int SLOT_TEXT_LATE_MSG = 28;
    private static final int SLOT_TEASER_CONFIG = 29;
    private static final int SLOT_TEXT_TEASER = 30;
    private static final int SLOT_PRE_TP_REMINDER = 31;
    private static final int SLOT_REWARD_ITEMS = 32;
    private static final int SLOT_REWARD_MODE = 33;
    private static final int SLOT_SUPPRESS_DROPS = 34;

    private static final int SLOT_BAR_COLOR = 37;
    private static final int SLOT_BAR_OVERLAY = 38;
    private static final int SLOT_DARKEN_SCREEN = 39;
    private static final int SLOT_DARKNESS_EFFECT = 40;
    private static final int SLOT_SHOW_REC = 41;
    private static final int SLOT_LATE_SPEC = 42;
    private static final int SLOT_RESPAWN_OVERRIDE = 43;
    private static final int SLOT_TEASER_COUNTDOWN = 44;

    private static final int SLOT_BACK_MENU = 45;
    private static final int SLOT_ARENA_TIME = 46;
    private static final int SLOT_ARENA_WEATHER = 47;
    private static final int SLOT_CLOSE = 49;

    private final ServerPlayer viewer;

    private BossConfigChestMenu(int containerId, Inventory playerInventory, ServerPlayer viewer, SimpleContainer container) {
        super(MenuType.GENERIC_9x6, containerId, playerInventory, container, 6);
        this.viewer = viewer;
        populateItems(container);
    }

    public static void open(ServerPlayer player) {
        if (player == null) {
            return;
        }
        if (!player.hasPermissions(2)) {
            player.sendSystemMessage(TextFormatUtil.parse("&c[BossConfig] このUIは管理者(OP)のみ使用できます。"));
            return;
        }
        String presetId = StateStore.getInstance().getActiveBossPresetId();
        Component title = TextFormatUtil.parse("&4&lボス戦設定 &7[" + presetId + "]");
        player.openMenu(new SimpleMenuProvider(
                (containerId, playerInventory, p) -> new BossConfigChestMenu(containerId, playerInventory, player, new SimpleContainer(54)),
                title
        ));
    }

    private void populateItems(SimpleContainer container) {
        ItemStack filler = createButton(Items.GRAY_STAINED_GLASS_PANE, "&8 ", List.of());
        for (int i = 0; i < 54; i++) {
            container.setItem(i, filler.copy());
        }

        StateStore.BossEventPreset p = StateStore.getInstance().getActiveBossPreset();
        boolean bossActive = BossEventManager.getInstance().isBossEventActive();
        boolean teaserActive = BossEventManager.getInstance().isTeaserCountdownActive();

        container.setItem(SLOT_PRESET, createButton(
                Items.BOOKSHELF,
                "&6&lプリセット管理 &7[" + p.id + "]",
                List.of(
                        "&f登録数: &e" + StateStore.getInstance().getBossPresets().size() + "件",
                        "&a▶ クリックでプリセット選択・作成画面へ"
                )
        ));

        container.setItem(SLOT_PREPARE, createButton(
                Items.BELL,
                "&e&l[実行] ボス発火 (/event boss-event)",
                List.of(
                        bossActive ? "&c※すでにボスイベント進行中"
                                : (p.teaserEnabled && p.teaserDelaySeconds > 0
                                ? "&a▶ 匂わせチャット送信 → " + p.teaserDelaySeconds + "秒後に全員TP"
                                : "&a▶ 即座に全員をTP＆予告文送信")
                )
        ));
        container.setItem(SLOT_PREPARE_NOW, createButton(
                Items.ENDER_EYE,
                teaserActive ? "&c&l[待機中] 即時TP / 右クリックで中止" : "&6&l[実行] 待機なし即時TP (/event boss-event now)",
                teaserActive
                        ? List.of("&a▶ 左クリック: 待機をスキップして今すぐTP", "&c▶ 右クリック: 匂わせ待機タイマーをキャンセル")
                        : List.of("&7匂わせ秒数をスキップし、今すぐ全員をアリーナへTPします")
        ));
        container.setItem(SLOT_BATTLE_START, createButton(
                Items.DIAMOND_SWORD,
                "&4&l[実行] ボス戦闘開始 (/event boss-event-start)",
                List.of("&a▶ クリックで扉破壊＆ボス登場演出")
        ));
        container.setItem(SLOT_END, createButton(
                Items.MILK_BUCKET,
                "&a&l[実行] ボス終了・復元 (/event boss-event-end)",
                List.of("&a▶ クリックで座標・扉ブロックを復元")
        ));
        container.setItem(SLOT_GIVE_REWARD, createButton(
                Items.CHEST_MINECART,
                "&6&l[実行] ボス報酬を配布 (/event boss-reward give)",
                List.of(
                        "&f登録報酬: &e" + p.rewardItemSnbtList.size() + "枠",
                        "&f配布方式: &b" + BossEventManager.formatRewardModeLabel(p.rewardDistributionMode, p.rewardWinnerCount),
                        "&a▶ クリックで参加者へ報酬配布（満杯時は専用BOX保管）"
                )
        ));
        container.setItem(SLOT_RESET, createButton(
                Items.BARRIER,
                "&c&lプリセットを初期値へリセット",
                List.of("&7誤操作防止のため &eShift+クリック &7で実行")
        ));

        // Row 1: TP & 扉
        container.setItem(SLOT_TP_HERE, createButton(
                Items.ENDER_PEARL,
                "&b&lTP場所を現在位置に設定",
                List.of(
                        "&f現在設定: &e" + HomeManager.formatDimensionName(p.arenaDimension),
                        String.format("&f座標: &b%.1f, %.1f, %.1f &7(Yaw: %.0f)", p.arenaX, p.arenaY, p.arenaZ, p.arenaYaw),
                        "&a▶ クリックであなたの現在位置・向きを保存"
                )
        ));
        container.setItem(SLOT_TP_TEST, createButton(
                Items.COMPASS,
                "&a&l設定済みTP場所へテストTP",
                List.of("&7自分だけ設定済みのアリーナ座標へ移動します")
        ));
        container.setItem(SLOT_DOOR_WAND, createButton(
                Items.NETHERITE_SWORD,
                "&c&l扉 範囲指定ワンドを入手",
                List.of(
                        "&fPos1: " + (p.doorHasPos1 ? String.format("&e(%d, %d, %d)", p.doorPos1X, p.doorPos1Y, p.doorPos1Z) : "&c未設定"),
                        "&fPos2: " + (p.doorHasPos2 ? String.format("&b(%d, %d, %d)", p.doorPos2X, p.doorPos2Y, p.doorPos2Z) : "&c未設定"),
                        "&7体積: &e" + BossDoorWandHandler.countVolume(p) + " ブロック",
                        "&a▶ クリックで専用ネザライト剣を受け取る"
                )
        ));
        container.setItem(SLOT_DOOR_BLOCK, createButton(
                Items.BLACK_WOOL,
                "&e&l扉 破壊対象ブロック",
                List.of(
                        "&f現在: &b" + p.doorTargetBlock,
                        "&a▶ 左クリック: &fminecraft:black_wool ↔ all 切替",
                        "&e▶ 右クリック: &fチャット入力で任意ブロックID指定"
                )
        ));
        container.setItem(SLOT_DOOR_RESTORE, createButton(
                Items.PISTON,
                "&6&l終了時の扉ブロック自動復元: " + onOff(p.doorRestoreOnEnd),
                List.of("&7ボスイベント終了時に破壊した扉を元に戻します")
        ));
        container.setItem(SLOT_DOOR_EXPLOSION, createButton(
                Items.TNT,
                "&c&l扉破壊時の爆発演出: " + onOff(p.doorExplosionFx),
                List.of("&7クリックでON/OFF切替")
        ));
        container.setItem(SLOT_DOOR_LIGHTNING, createButton(
                Items.LIGHTNING_ROD,
                "&e&l扉破壊時の落雷演出: " + onOff(p.doorLightningFx),
                List.of("&7クリックでON/OFF切替")
        ));

        // Row 2: テキスト設定
        container.setItem(SLOT_TEXT_WARNING, textBtn(Items.WRITABLE_BOOK, "&c&l予告文（アリーナTP瞬間）", p.warningMessage));
        container.setItem(SLOT_TEXT_BOSS_NAME, textBtn(Items.NAME_TAG, "&4&l開始時ボス名（タイトル）", p.bossNameTitle));
        container.setItem(SLOT_TEXT_SUBTITLE, textBtn(Items.PAPER, "&7&l開始時サブタイトル", p.bossSubtitle));
        container.setItem(SLOT_TEXT_PREP_STATUS, textBtn(Items.CLOCK, "&e&l準備中ステータス名", p.preparingStatusName));
        container.setItem(SLOT_TEXT_BATTLE_STATUS, textBtn(Items.NETHER_STAR, "&4&l戦闘中ステータス名", p.battleStatusName));
        container.setItem(SLOT_TEXT_WAIT_BAR, textBtn(Items.ORANGE_BANNER, "&6&l準備中 BossBar名", p.waitingBossBarText));
        container.setItem(SLOT_TEXT_BATTLE_BAR, textBtn(Items.RED_BANNER, "&4&l戦闘中 BossBar名", p.battleBossBarText));

        // Row 3: 途中参加・匂わせ設定・報酬設定
        container.setItem(SLOT_TEXT_LATE_MSG, textBtn(Items.SPYGLASS, "&b&l途中参加観戦メッセージ", p.lateJoinSpectatorMessage));
        container.setItem(SLOT_TEASER_CONFIG, createButton(
                Items.SOUL_LANTERN,
                "&d&l事前匂わせ待機: " + onOff(p.teaserEnabled),
                List.of(
                        String.format("&f待機時間: &e%d秒 (%d分%d秒)", p.teaserDelaySeconds, p.teaserDelaySeconds / 60, p.teaserDelaySeconds % 60),
                        "&a▶ 左クリック: ON/OFF切替",
                        "&e▶ 右クリック: 待機秒数をチャット入力で変更"
                )
        ));
        container.setItem(SLOT_TEXT_TEASER, textBtn(Items.ECHO_SHARD, "&5&l開始時 匂わせチャット文", p.teaserMessage));
        container.setItem(SLOT_PRE_TP_REMINDER, createButton(
                Items.GOAT_HORN,
                "&c&lTP直前の追加匂わせ",
                List.of(
                        "&fタイミング: " + (p.preTpReminderSeconds > 0 ? "&eTP " + p.preTpReminderSeconds + "秒前" : "&7無効 (0秒)"),
                        "&7文面: &f" + preview(p.preTpReminderMessage),
                        "&a▶ 左クリック: 秒数切替 (0/30/60/120/180秒)",
                        "&e▶ 右クリック: 追加匂わせ文をチャット入力"
                )
        ));
        container.setItem(SLOT_REWARD_ITEMS, createButton(
                Items.CHEST,
                "&6&l報酬アイテム登録チェストを開く",
                List.of(
                        "&f現在登録数: &e" + p.rewardItemSnbtList.size() + " 枠",
                        "&a▶ クリックでアイテム出し入れ画面を開く"
                )
        ));
        container.setItem(SLOT_REWARD_MODE, createButton(
                Items.TOTEM_OF_UNDYING,
                "&e&l報酬配布方式: &b" + BossEventManager.formatRewardModeLabel(p.rewardDistributionMode, p.rewardWinnerCount),
                List.of(
                        "&f抽選時の当選人数設定: &e" + p.rewardWinnerCount + "人",
                        "&a▶ 左クリック: 全員配布 ↔ 抽選(セット) ↔ 抽選(1枠ずつ) 切替",
                        "&e▶ 右クリック: 当選人数をチャット入力で変更"
                )
        ));
        container.setItem(SLOT_SUPPRESS_DROPS, createButton(
                Items.HOPPER,
                "&c&lボス戦中のMobドロップ無効化: " + onOff(p.suppressArenaMobDrops),
                List.of(
                        "&7ONの時、戦闘中アリーナ周辺のMob通常ドロップを消去し",
                        "&7コマンドによる報酬配布に一本化します"
                )
        ));

        // Row 4: BossBar・エフェクト・挙動
        container.setItem(SLOT_BAR_COLOR, createButton(
                Items.RED_DYE,
                "&c&lBossBar 色: &e" + p.bossBarColor,
                List.of("&a▶ クリックで色を変更")
        ));
        container.setItem(SLOT_BAR_OVERLAY, createButton(
                Items.LADDER,
                "&e&lBossBar スタイル: &b" + p.bossBarOverlay,
                List.of("&a▶ クリックでスタイルを変更")
        ));
        container.setItem(SLOT_DARKEN_SCREEN, createButton(
                Items.OBSIDIAN,
                "&8&l画面暗転 (darkenScreen): " + onOff(p.darkenScreen),
                List.of("&7クリックでON/OFF切替")
        ));
        container.setItem(SLOT_DARKNESS_EFFECT, createButton(
                Items.SCULK_SENSOR,
                "&5&l開始時 暗闇エフェクト: " + onOff(p.darknessEffectEnabled),
                List.of(
                        "&f時間: &e" + p.darknessEffectTicks + " tick (" + (p.darknessEffectTicks / 20.0) + "秒)",
                        "&a▶ 左クリック: ON/OFF切替",
                        "&e▶ 右クリック: 時間変更 (20/40/60/100/200t)"
                )
        ));
        container.setItem(SLOT_SHOW_REC, createButton(
                Items.ENDER_EYE,
                "&d&l撮影モードへBossBar表示: " + onOff(p.showBossBarToRecordingMode),
                List.of("&7クリックでON/OFF切替")
        ));
        container.setItem(SLOT_LATE_SPEC, createButton(
                Items.RECOVERY_COMPASS,
                "&b&l途中参加者の観戦モード: " + onOff(p.lateJoinSpectatorEnabled),
                List.of("&7クリックでON/OFF切替")
        ));
        container.setItem(SLOT_RESPAWN_OVERRIDE, createButton(
                Items.RED_BED,
                "&a&lリスポーン地点上書き: " + onOff(p.setWorldAndPlayerRespawn),
                List.of("&7準備時に全員のリスポーン先をアリーナに設定します")
        ));
        container.setItem(SLOT_TEASER_COUNTDOWN, createButton(
                Items.EXPERIENCE_BOTTLE,
                "&5&l匂わせ中のカウントダウン表示: " + onOff(p.showTeaserCountdown),
                List.of("&7OFF推奨（サプライズ重視で通常HUDを維持）")
        ));

        container.setItem(SLOT_BACK_MENU, createButton(
                Items.ARROW,
                "&e&l◀ 交流会メニューへ戻る",
                List.of("&7/event menu を開きます")
        ));
        container.setItem(SLOT_ARENA_TIME, createButton(
                Items.CLOCK,
                "&e&lボス戦中の時間: &b" + formatArenaTime(p.arenaTimeOfDay),
                List.of("&a▶ クリックで切替 (変更なし / 朝 / 昼 / 夕 / 深夜)")
        ));
        container.setItem(SLOT_ARENA_WEATHER, createButton(
                Items.WATER_BUCKET,
                "&b&lボス戦中の天気: &e" + p.arenaWeather,
                List.of("&a▶ クリックで切替 (KEEP / CLEAR / RAIN / THUNDER)")
        ));
        container.setItem(SLOT_CLOSE, createButton(
                Items.OAK_DOOR,
                "&7&l閉じる",
                List.of()
        ));
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public void clicked(int slotId, int button, ClickType clickType, Player player) {
        if (slotId >= 0 && slotId < 54 && (clickType == ClickType.PICKUP || clickType == ClickType.QUICK_MOVE)) {
            handleClick(slotId, button, clickType);
        }
        broadcastFullState();
    }

    private void handleClick(int slotId, int button, ClickType clickType) {
        if (!viewer.hasPermissions(2)) {
            viewer.closeContainer();
            return;
        }
        StateStore store = StateStore.getInstance();
        StateStore.BossEventPreset p = store.getActiveBossPreset();
        MinecraftServer server = viewer.getServer();

        switch (slotId) {
            case SLOT_PRESET -> {
                clickSound();
                BossPresetSelectMenu.open(viewer);
            }
            case SLOT_PREPARE -> {
                clickSound();
                viewer.closeContainer();
                if (server != null) {
                    BossEventManager.getInstance().prepareBossEvent(server, viewer.createCommandSourceStack());
                }
            }
            case SLOT_PREPARE_NOW -> {
                clickSound();
                viewer.closeContainer();
                if (server != null) {
                    if (button == 1 && BossEventManager.getInstance().isTeaserCountdownActive()) {
                        BossEventManager.getInstance().cancelBossTeaser(server, viewer.createCommandSourceStack());
                    } else {
                        BossEventManager.getInstance().prepareBossEventImmediate(server, viewer.createCommandSourceStack());
                    }
                }
            }
            case SLOT_BATTLE_START -> {
                clickSound();
                viewer.closeContainer();
                if (server != null) {
                    BossEventManager.getInstance().startBossBattle(server, viewer.createCommandSourceStack());
                }
            }
            case SLOT_END -> {
                clickSound();
                viewer.closeContainer();
                if (server != null) {
                    BossEventManager.getInstance().endBossEvent(server, viewer.createCommandSourceStack());
                }
            }
            case SLOT_GIVE_REWARD -> {
                clickSound();
                viewer.closeContainer();
                if (server != null) {
                    BossEventManager.getInstance().distributeBossRewards(server, p.id, null, viewer.createCommandSourceStack());
                }
            }
            case SLOT_RESET -> {
                if (clickType == ClickType.QUICK_MOVE) {
                    clickSound();
                    store.resetBossPreset(p.id);
                    viewer.sendSystemMessage(TextFormatUtil.parse("&e[BossConfig] プリセット「" + p.id + "」を初期値へリセットしました。"));
                    open(viewer);
                }
            }
            case SLOT_TP_HERE -> {
                clickSound();
                p.arenaDimension = viewer.serverLevel().dimension().location().toString();
                p.arenaX = viewer.getX();
                p.arenaY = viewer.getY();
                p.arenaZ = viewer.getZ();
                p.arenaYaw = viewer.getYRot();
                p.arenaPitch = viewer.getXRot();
                store.saveBossPreset(p);
                viewer.sendSystemMessage(TextFormatUtil.parse(String.format(
                        "&a[BossConfig] TP場所を現在位置に設定しました: &b(%.1f, %.1f, %.1f)",
                        p.arenaX, p.arenaY, p.arenaZ
                )));
                open(viewer);
            }
            case SLOT_TP_TEST -> {
                clickSound();
                viewer.closeContainer();
                if (server != null) {
                    ResourceLocation dimId = ResourceLocation.tryParse(p.arenaDimension);
                    ServerLevel level = dimId != null ? server.getLevel(ResourceKey.create(Registries.DIMENSION, dimId)) : server.getLevel(Level.OVERWORLD);
                    if (level != null) {
                        viewer.resetFallDistance();
                        viewer.setDeltaMovement(0, 0, 0);
                        viewer.teleportTo(level, p.arenaX, p.arenaY, p.arenaZ, p.arenaYaw, p.arenaPitch);
                        viewer.sendSystemMessage(TextFormatUtil.parse("&a[BossConfig] 設定済みアリーナ座標へテストTPしました。"));
                    }
                }
            }
            case SLOT_DOOR_WAND -> {
                clickSound();
                ItemStack wand = BossDoorWandItem.createWand();
                if (!viewer.getInventory().add(wand)) {
                    viewer.drop(wand, false);
                }
                viewer.sendSystemMessage(TextFormatUtil.parse("&4[BossConfig] &aボス扉 範囲指定ワンド（ネザライトの剣）を付与しました。"));
                BossDoorWandHandler.sendDoorSummary(viewer);
            }
            case SLOT_DOOR_BLOCK -> {
                clickSound();
                if (button == 1) {
                    BossConfigInputManager.getInstance().beginInput(viewer, BossConfigInputManager.InputField.DOOR_TARGET_BLOCK);
                } else {
                    p.doorTargetBlock = "all".equalsIgnoreCase(p.doorTargetBlock) ? "minecraft:black_wool" : "all";
                    store.saveBossPreset(p);
                    open(viewer);
                }
            }
            case SLOT_DOOR_RESTORE -> {
                clickSound();
                p.doorRestoreOnEnd = !p.doorRestoreOnEnd;
                store.saveBossPreset(p);
                open(viewer);
            }
            case SLOT_DOOR_EXPLOSION -> {
                clickSound();
                p.doorExplosionFx = !p.doorExplosionFx;
                store.saveBossPreset(p);
                open(viewer);
            }
            case SLOT_DOOR_LIGHTNING -> {
                clickSound();
                p.doorLightningFx = !p.doorLightningFx;
                store.saveBossPreset(p);
                open(viewer);
            }
            case SLOT_TEXT_WARNING -> BossConfigInputManager.getInstance().beginInput(viewer, BossConfigInputManager.InputField.WARNING_MESSAGE);
            case SLOT_TEXT_BOSS_NAME -> BossConfigInputManager.getInstance().beginInput(viewer, BossConfigInputManager.InputField.BOSS_NAME_TITLE);
            case SLOT_TEXT_SUBTITLE -> BossConfigInputManager.getInstance().beginInput(viewer, BossConfigInputManager.InputField.BOSS_SUBTITLE);
            case SLOT_TEXT_PREP_STATUS -> BossConfigInputManager.getInstance().beginInput(viewer, BossConfigInputManager.InputField.PREPARING_STATUS);
            case SLOT_TEXT_BATTLE_STATUS -> BossConfigInputManager.getInstance().beginInput(viewer, BossConfigInputManager.InputField.BATTLE_STATUS);
            case SLOT_TEXT_WAIT_BAR -> BossConfigInputManager.getInstance().beginInput(viewer, BossConfigInputManager.InputField.WAITING_BOSSBAR);
            case SLOT_TEXT_BATTLE_BAR -> BossConfigInputManager.getInstance().beginInput(viewer, BossConfigInputManager.InputField.BATTLE_BOSSBAR);
            case SLOT_TEXT_LATE_MSG -> BossConfigInputManager.getInstance().beginInput(viewer, BossConfigInputManager.InputField.LATE_JOIN_MESSAGE);
            case SLOT_TEASER_CONFIG -> {
                clickSound();
                if (button == 1) {
                    BossConfigInputManager.getInstance().beginInput(viewer, BossConfigInputManager.InputField.TEASER_DELAY_SECONDS);
                } else {
                    p.teaserEnabled = !p.teaserEnabled;
                    store.saveBossPreset(p);
                    open(viewer);
                }
            }
            case SLOT_TEXT_TEASER -> BossConfigInputManager.getInstance().beginInput(viewer, BossConfigInputManager.InputField.TEASER_MESSAGE);
            case SLOT_PRE_TP_REMINDER -> {
                clickSound();
                if (button == 1) {
                    BossConfigInputManager.getInstance().beginInput(viewer, BossConfigInputManager.InputField.PRE_TP_REMINDER_MESSAGE);
                } else {
                    int next = REMINDER_SECONDS[0];
                    for (int i = 0; i < REMINDER_SECONDS.length; i++) {
                        if (REMINDER_SECONDS[i] == p.preTpReminderSeconds) {
                            next = REMINDER_SECONDS[(i + 1) % REMINDER_SECONDS.length];
                            break;
                        }
                    }
                    p.preTpReminderSeconds = next;
                    store.saveBossPreset(p);
                    open(viewer);
                }
            }
            case SLOT_REWARD_ITEMS -> {
                clickSound();
                BossRewardEditMenu.open(viewer);
            }
            case SLOT_REWARD_MODE -> {
                clickSound();
                if (button == 1) {
                    BossConfigInputManager.getInstance().beginInput(viewer, BossConfigInputManager.InputField.REWARD_WINNER_COUNT);
                } else {
                    int idx = REWARD_MODES.indexOf(p.rewardDistributionMode.toUpperCase());
                    p.rewardDistributionMode = REWARD_MODES.get((idx + 1) % REWARD_MODES.size());
                    store.saveBossPreset(p);
                    open(viewer);
                }
            }
            case SLOT_SUPPRESS_DROPS -> {
                clickSound();
                p.suppressArenaMobDrops = !p.suppressArenaMobDrops;
                store.saveBossPreset(p);
                open(viewer);
            }
            case SLOT_BAR_COLOR -> {
                clickSound();
                int idx = BOSSBAR_COLORS.indexOf(p.bossBarColor.toUpperCase());
                p.bossBarColor = BOSSBAR_COLORS.get((idx + 1) % BOSSBAR_COLORS.size());
                store.saveBossPreset(p);
                BossEventManager.getInstance().syncBossBarForAll(server);
                open(viewer);
            }
            case SLOT_BAR_OVERLAY -> {
                clickSound();
                int idx = BOSSBAR_OVERLAYS.indexOf(p.bossBarOverlay.toUpperCase());
                p.bossBarOverlay = BOSSBAR_OVERLAYS.get((idx + 1) % BOSSBAR_OVERLAYS.size());
                store.saveBossPreset(p);
                BossEventManager.getInstance().syncBossBarForAll(server);
                open(viewer);
            }
            case SLOT_DARKEN_SCREEN -> {
                clickSound();
                p.darkenScreen = !p.darkenScreen;
                store.saveBossPreset(p);
                BossEventManager.getInstance().syncBossBarForAll(server);
                open(viewer);
            }
            case SLOT_DARKNESS_EFFECT -> {
                clickSound();
                if (button == 1) {
                    int next = DARKNESS_TICKS[0];
                    for (int i = 0; i < DARKNESS_TICKS.length; i++) {
                        if (DARKNESS_TICKS[i] == p.darknessEffectTicks) {
                            next = DARKNESS_TICKS[(i + 1) % DARKNESS_TICKS.length];
                            break;
                        }
                    }
                    p.darknessEffectTicks = next;
                } else {
                    p.darknessEffectEnabled = !p.darknessEffectEnabled;
                }
                store.saveBossPreset(p);
                open(viewer);
            }
            case SLOT_SHOW_REC -> {
                clickSound();
                p.showBossBarToRecordingMode = !p.showBossBarToRecordingMode;
                store.saveBossPreset(p);
                BossEventManager.getInstance().syncBossBarForAll(server);
                open(viewer);
            }
            case SLOT_LATE_SPEC -> {
                clickSound();
                p.lateJoinSpectatorEnabled = !p.lateJoinSpectatorEnabled;
                store.saveBossPreset(p);
                open(viewer);
            }
            case SLOT_RESPAWN_OVERRIDE -> {
                clickSound();
                p.setWorldAndPlayerRespawn = !p.setWorldAndPlayerRespawn;
                store.saveBossPreset(p);
                open(viewer);
            }
            case SLOT_TEASER_COUNTDOWN -> {
                clickSound();
                p.showTeaserCountdown = !p.showTeaserCountdown;
                store.saveBossPreset(p);
                BossEventManager.getInstance().syncBossBarForAll(server);
                open(viewer);
            }
            case SLOT_BACK_MENU -> {
                clickSound();
                EventStartManager.getInstance().openMenu(viewer);
            }
            case SLOT_ARENA_TIME -> {
                clickSound();
                long next = ARENA_TIMES[0];
                for (int i = 0; i < ARENA_TIMES.length; i++) {
                    if (ARENA_TIMES[i] == p.arenaTimeOfDay) {
                        next = ARENA_TIMES[(i + 1) % ARENA_TIMES.length];
                        break;
                    }
                }
                p.arenaTimeOfDay = next;
                store.saveBossPreset(p);
                open(viewer);
            }
            case SLOT_ARENA_WEATHER -> {
                clickSound();
                int idx = ARENA_WEATHERS.indexOf(p.arenaWeather.toUpperCase());
                p.arenaWeather = ARENA_WEATHERS.get((idx + 1) % ARENA_WEATHERS.size());
                store.saveBossPreset(p);
                open(viewer);
            }
            case SLOT_CLOSE -> {
                clickSound();
                viewer.closeContainer();
            }
            default -> {
            }
        }
    }

    private void clickSound() {
        viewer.playNotifySound(SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.MASTER, 0.7f, 1.0f);
    }

    private static String onOff(boolean v) {
        return v ? "&aON" : "&cOFF";
    }

    private static String formatArenaTime(long time) {
        if (time < 0L) return "変更なし";
        if (time == 0L) return "朝 (0)";
        if (time == 6000L) return "昼 (6000)";
        if (time == 13000L) return "夕 (13000)";
        if (time == 18000L) return "深夜 (18000)";
        return String.valueOf(time);
    }

    private static String preview(String current) {
        if (current == null || current.isBlank()) {
            return "(なし)";
        }
        return current.length() > 36 ? current.substring(0, 36) + "..." : current;
    }

    private static ItemStack textBtn(Item item, String title, String current) {
        return createButton(item, title, List.of(
                "&7現在値: &f" + preview(current),
                "&a▶ クリックしてチャット入力で変更"
        ));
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
