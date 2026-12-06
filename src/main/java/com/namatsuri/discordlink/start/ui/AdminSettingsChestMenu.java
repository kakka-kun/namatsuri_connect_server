package com.namatsuri.discordlink.start.ui;

import com.namatsuri.discordlink.analytics.AnalyticsWebServer;
import com.namatsuri.discordlink.bridge.DiscordBridgeManager;
import com.namatsuri.discordlink.config.DiscordLinkConfig;
import com.namatsuri.discordlink.home.HomeManager;
import com.namatsuri.discordlink.spawn.SpawnLocationManager;
import com.namatsuri.discordlink.start.CheckpointManager;
import com.namatsuri.discordlink.start.EventStartManager;
import com.namatsuri.discordlink.start.boss.BossConfigChestMenu;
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
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.ArrayList;
import java.util.List;

/**
 * /event menu から開ける、全機能・全TOML設定（namatsuri_discord-common.toml）統合管理GUI。
 */
public final class AdminSettingsChestMenu extends ChestMenu {
    public enum Category {
        HOME("&6&l全機能・TOML設定 メニュー"),
        START("&a&l[start] イベント・TP設定"),
        SLEEP_VOTE("&e&l[sleep_vote] 夜スキップ投票設定"),
        WELCOME("&b&l[welcome] 入室・退室メッセージ"),
        TAB("&d&l[tab] TABリスト設定"),
        IME("&f&l[ime] 日本語変換 (Google IME)"),
        HOME_CFG("&6&l[home] 共有拠点 (/home) 設定"),
        VISUAL("&5&l[visual_bridge] ビジュアルMOD連携"),
        ANALYTICS("&3&l[analytics] Webアナリティクス"),
        DISCORD_CHAT("&9&l[discord / chat] Discord連携設定"),
        COMPAT_CHEST("&e&l[mowzies / chest] MOD連携・プライベートチェスト"),
        ACTIONS("&c&lスポーン・RTP・中間地点 操作");

        final String title;

        Category(String title) {
            this.title = title;
        }
    }

    private record SlotEntry(Item icon, String title, List<String> lore, Runnable onClick) {
    }

    private final ServerPlayer viewer;
    private final Category category;
    private final List<SlotEntry> entries = new ArrayList<>();

    private AdminSettingsChestMenu(int containerId, Inventory playerInventory, ServerPlayer viewer, Category category, SimpleContainer container) {
        super(MenuType.GENERIC_9x6, containerId, playerInventory, container, 6);
        this.viewer = viewer;
        this.category = category;
        buildEntries();
        populate(container);
    }

    public static void open(ServerPlayer player, Category category) {
        if (player == null || !player.hasPermissions(2)) {
            return;
        }
        Category cat = category == null ? Category.HOME : category;
        player.openMenu(new SimpleMenuProvider(
                (containerId, inv, p) -> new AdminSettingsChestMenu(containerId, inv, player, cat, new SimpleContainer(54)),
                TextFormatUtil.parse(cat.title)
        ));
    }

    private void buildEntries() {
        DiscordLinkConfig cfg = DiscordLinkConfig.INSTANCE;
        if (category == Category.HOME) {
            addCat(Items.EMERALD_BLOCK, "&a&l[start] イベント・TP・日付境界", Category.START, "開始タイトル・HUD・ランダムTP・04:00日付境界");
            addCat(Items.RED_BED, "&e&l[sleep_vote] 夜スキップ投票", Category.SLEEP_VOTE, "投票時間・即時可決割合・クールダウン");
            addCat(Items.OAK_SIGN, "&b&l[welcome] 入室・退室メッセージ", Category.WELCOME, "バニラ通知抑制・個別案内・効果音");
            addCat(Items.NAME_TAG, "&d&l[tab] TABリスト・Ping表示", Category.TAB, "更新間隔・Pingしきい値・OP接頭辞");
            addCat(Items.WRITABLE_BOOK, "&f&l[ime] 日本語変換 (Google IME)", Category.IME, "ローマ字変換・漢字変換・表示形式");
            addCat(Items.COMPASS, "&6&l[home] 共有拠点 (/home) 設定", Category.HOME_CFG, "クールダウン・安全探索半径・耐性付与");
            addCat(Items.AMETHYST_SHARD, "&5&l[visual_bridge] ビジュアルMOD連携", Category.VISUAL, "演出パケット・アクセントカラー・時間");
            addCat(Items.SPYGLASS, "&3&l[analytics] Webアナリティクス", Category.ANALYTICS, "WebサーバーON/OFF・ポート・サンプリング間隔");
            addCat(Items.BLUE_DYE, "&9&l[discord / chat] Discord連携設定", Category.DISCORD_CHAT, "Botトークン・チャンネルID・チャット転送");
            addCat(Items.CHEST, "&e&l[mowzies / chest] MOD連携・保護チェスト", Category.COMPAT_CHEST, "仮面攻撃無効化・実績共有・プライベートチェスト");
            addCat(Items.ENDER_PEARL, "&c&lスポーン・RTP・中間地点 操作", Category.ACTIONS, "初期スポ/村リスポーン・任意RTP・チェックポイント");
            entries.add(new SlotEntry(
                    Items.WITHER_SKELETON_SKULL,
                    "&4&lボス戦・報酬設定 (/event boss-config)",
                    List.of("&7ボスプリセット・匂わせ・時間/天気・報酬チェスト設定"),
                    () -> BossConfigChestMenu.open(viewer)
            ));
            return;
        }

        switch (category) {
            case START -> {
                addBool("入室時モード選択UI自動表示", cfg.startOpenModeSelectOnJoin);
                addBool("開始効果音を鳴らす", cfg.startPlaySound);
                addBool("ボスバーHUD表示", cfg.startHudBossBarEnabled);
                addStr("ボスバーHUDテキスト", cfg.startHudBossBarText);
                addStr("ボスバー色", cfg.startHudBossBarColor);
                addBool("サイドバーHUD表示", cfg.startHudSidebarEnabled);
                addStr("サイドバータイトル", cfg.startHudSidebarTitle);
                addInt("ランダムTP最大試行回数", cfg.startTpMaxAttempts, 8, 512);
                addInt("ランダムTP最小間隔ブロック", cfg.startTpMinSpacingBlocks, 0, 64);
                addInt("ランダムTP最低地上Y", cfg.startTpMinSurfaceY, -64, 319);
                addBool("ランダムTP直後の耐性付与", cfg.startTpGiveBriefResistance);
                addInt("「今日」日付切替時刻(JST)", cfg.startDayBoundaryHourJst, 0, 23);
                addStr("メインタイトル(MOD)", cfg.startTitle);
                addStr("サブタイトル(MOD)", cfg.startSubtitle);
                addStr("メインタイトル(バニラ)", cfg.startVanillaTitle);
                addStr("サブタイトル(バニラ)", cfg.startVanillaSubtitle);
            }
            case SLEEP_VOTE -> {
                addBool("夜スキップ投票を有効化", cfg.sleepVoteEnabled);
                addInt("投票受付時間 (秒)", cfg.sleepVoteDurationSeconds, 10, 300);
                addInt("即時可決の賛成割合 (%)", cfg.sleepVoteInstantPassPercentage, 1, 100);
                addInt("否決後クールダウン (秒)", cfg.sleepVoteCooldownSeconds, 5, 600);
                addBool("母数からOP/クリエイティブ除外", cfg.sleepVoteExcludeOpsFromTotal);
            }
            case WELCOME -> {
                addBool("カスタムWelcomeを有効化", cfg.welcomeEnabled);
                addBool("バニラ入室・退出通知を抑制", cfg.welcomeSuppressVanillaJoinLeave);
                addStr("通常参加全体チャット書式", cfg.welcomeJoinBroadcastFormat);
                addStr("初参加全体チャット書式", cfg.welcomeFirstJoinBroadcastFormat);
                addStr("退出全体チャット書式", cfg.welcomeLeaveBroadcastFormat);
                addBool("本人への個別案内を有効化", cfg.welcomePersonalEnabled);
                addBool("入室時効果音を鳴らす", cfg.welcomePlayJoinSound);
            }
            case TAB -> {
                addBool("TABカスタマイズを有効化", cfg.tabEnabled);
                addInt("更新間隔 (tick)", cfg.tabUpdateIntervalTicks, 5, 200);
                addStr("Ping表示方式", cfg.tabPingDisplayMode);
                addInt("Ping良好しきい値 (ms)", cfg.tabPingGoodThresholdMs, 10, 500);
                addInt("Ping注意しきい値 (ms)", cfg.tabPingWarnThresholdMs, 20, 2000);
                addStr("OPプレフィックス", cfg.tabOpPrefix);
                addStr("一般プレフィックス", cfg.tabDefaultPrefix);
                addBool("OPを最上部にソート", cfg.tabSortOpFirst);
                addBool("既存チームを上書き", cfg.tabOverrideExistingTeams);
            }
            case IME -> {
                addBool("ローマ字変換を有効化", cfg.imeEnabled);
                addBool("Google漢字変換を有効化", cfg.imeKanjiEnabled);
                addStr("表示モード (BOTH/INLINE/HOVER)", cfg.imeDisplayMode);
                addStr("スキップ接頭辞", cfg.imeBypassPrefix);
                addInt("APIタイムアウト (ms)", cfg.imeTimeoutMs, 500, 10000);
            }
            case HOME_CFG -> {
                addInt("/home クールダウン (秒)", cfg.homeTeleportCooldownSeconds, 0, 3600);
                addInt("安全地点探索半径 (ブロック)", cfg.homeSafeSearchRadius, 4, 48);
                addBool("TP直後の耐性付与", cfg.homeGiveBriefResistance);
            }
            case VISUAL -> {
                addBool("ビジュアルMOD連携を有効化", cfg.visualBridgeEnabled);
                addBool("MOD導入者の重複バニラHUD非表示", cfg.visualBridgeHideVanillaHudForModdedClients);
                addStr("アクセントカラー (#RRGGBB)", cfg.visualBridgeAccentColorHex);
                addInt("開始バナー表示時間 (tick)", cfg.visualBridgeStartBannerDurationTicks, 20, 400);
                addInt("ウェルカムトースト時間 (tick)", cfg.visualBridgeWelcomeToastDurationTicks, 20, 300);
                addInt("TPフラッシュ時間 (tick)", cfg.visualBridgeTeleportFlashDurationTicks, 5, 100);
            }
            case ANALYTICS -> {
                addBool("Webアナリティクスを有効化", cfg.analyticsEnabled);
                addStr("バインドホスト", cfg.analyticsHost);
                addInt("Webポート番号", cfg.analyticsPort, 1024, 65535);
                addInt("サンプリング間隔 (秒)", cfg.analyticsSampleIntervalSeconds, 1, 60);
                addInt("履歴保持点数", cfg.analyticsHistorySize, 30, 2880);
            }
            case DISCORD_CHAT -> {
                addStr("Botトークン", cfg.botToken);
                addStr("デフォルトチャンネルID", cfg.defaultChannelId);
                addInt("APIタイムアウト (秒)", cfg.requestTimeoutSeconds, 3, 60);
                addBool("連携チャットを有効化", cfg.chatEnabled);
                addStr("チャットチャンネルID", cfg.chatChannelId);
                addBool("MC → Discord 送信", cfg.mcToDiscord);
                addBool("Discord → MC 送信", cfg.discordToMc);
                addBool("参加/退出メッセージ送信", cfg.sendJoinLeaveMessages);
                addBool("ステータスEmbed有効", cfg.statusEnabled);
                addStr("ステータスEmbedサーバー名", cfg.statusServerName);
                addBool("起動時Embed有効", cfg.startupEnabled);
            }
            case COMPAT_CHEST -> {
                addBool("仮面(Misery)のプレイヤー攻撃無効化", cfg.mowziesDisableMaskPlayerAttack);
                addBool("Mowzie'sボス実績を周辺プレイヤーと共有", cfg.mowziesShareBossAdvancements);
                addInt("実績共有の周囲半径 (ブロック)", cfg.mowziesAdvancementShareRadius, 8, 512);
                addBool("プライベートチェスト機能を有効化", cfg.privateChestEnabled);
                addInt("1人あたりチェスト上限枠数", cfg.privateChestMaxSlotsPerPlayer, 1, 27);
                addBool("Carry-On による持ち運びをブロック", cfg.privateChestBlockCarryOn);
                addBool("チェックポイントをボス戦中のみ有効化", cfg.checkpointOnlyDuringBossEvent);
                addBool("チェックポイント通過時にボス戦リスポーン更新", cfg.checkpointUpdateBossRespawn);
                addBool("Sit機能（階段・ハーフブロック着席）", cfg.sitEnabled);
                addBool("畑（耕地）の踏み荒らしを防止", cfg.preventFarmlandTrample);
            }
            case ACTIONS -> {
                entries.add(new SlotEntry(Items.OAK_SAPLING, "&a&l初期スポーン地点を現在位置に設定",
                        List.of("&7初参加時の出現座標 (/event spawn initial here)"),
                        () -> {
                            SpawnLocationManager.getInstance().setInitialHere(viewer);
                            open(viewer, Category.ACTIONS);
                        }));
                entries.add(new SlotEntry(Items.RED_BED, "&b&l死亡リスポーン地点(村)を現在位置に設定",
                        List.of("&7個人ベッドがない時の復活座標 (/event spawn respawn here)"),
                        () -> {
                            SpawnLocationManager.getInstance().setRespawnHere(viewer);
                            open(viewer, Category.ACTIONS);
                        }));
                entries.add(new SlotEntry(Items.CAMPFIRE, "&6&l主拠点(main-home)を現在位置に設定",
                        List.of("&7/event main-home here を実行"),
                        () -> {
                            HomeManager.getInstance().setMainHomeHere(viewer);
                            open(viewer, Category.ACTIONS);
                        }));
                entries.add(new SlotEntry(Items.PAPER, "&e&l現在のスポーン設定を確認",
                        List.of("&7チャットに初期スポ/リスポーン設定を表示"),
                        () -> SpawnLocationManager.getInstance().sendInfo(viewer.createCommandSourceStack())));
                entries.add(new SlotEntry(Items.ENDER_PEARL, "&a&l任意RTP: 本日の新規ユーザー",
                        List.of("&7/event rtp new を即時実行"),
                        () -> {
                            viewer.closeContainer();
                            EventStartManager.getInstance().executeArbitraryRandomTp(
                                    viewer.getServer(), EventStartManager.RtpTargetFilter.NEW_TODAY, null, null, viewer.createCommandSourceStack()
                            );
                        }));
                entries.add(new SlotEntry(Items.ENDER_EYE, "&d&l任意RTP: オンライン全員",
                        List.of("&7/event rtp all を即時実行 (除外対象は保護)"),
                        () -> {
                            viewer.closeContainer();
                            EventStartManager.getInstance().executeArbitraryRandomTp(
                                    viewer.getServer(), EventStartManager.RtpTargetFilter.ALL, null, null, viewer.createCommandSourceStack()
                            );
                        }));
                entries.add(new SlotEntry(Items.LIGHT_WEIGHTED_PRESSURE_PLATE, "&6&l中間地点一覧を表示",
                        List.of("&7登録済みアスレチック中間地点を確認"),
                        () -> CheckpointManager.getInstance().sendList(viewer.createCommandSourceStack())));
            }
            default -> {
            }
        }
    }

    private void addCat(Item icon, String title, Category target, String desc) {
        entries.add(new SlotEntry(icon, title, List.of("&7" + desc, "&a▶ クリックで設定を開く"), () -> open(viewer, target)));
    }

    private void addBool(String label, ModConfigSpec.BooleanValue val) {
        boolean cur = val.get();
        entries.add(new SlotEntry(
                cur ? Items.LIME_DYE : Items.GRAY_DYE,
                "&f" + label + ": " + (cur ? "&aON" : "&cOFF"),
                List.of("&a▶ クリックでON/OFF切替＆保存"),
                () -> {
                    val.set(!cur);
                    DiscordLinkConfig.saveConfig();
                    DiscordBridgeManager.getInstance().onConfigReloaded();
                    EventStartManager.getInstance().onConfigReloaded();
                    TabListManager.getInstance().onConfigReloaded();
                    AnalyticsWebServer.getInstance().restartIfNeeded();
                    viewer.sendSystemMessage(TextFormatUtil.parse("&a[AdminConfig] &f" + label + " を " + (!cur ? "&aON" : "&cOFF") + " &fに保存しました。"));
                    open(viewer, category);
                }
        ));
    }

    private void addInt(String label, ModConfigSpec.IntValue val, int min, int max) {
        entries.add(new SlotEntry(
                Items.CLOCK,
                "&e" + label + ": &b" + val.get(),
                List.of("&7範囲: " + min + " 〜 " + max, "&a▶ クリックしてチャット入力で変更"),
                () -> AdminConfigInputManager.getInstance().beginIntEdit(viewer, label, val, min, max, category)
        ));
    }

    private void addStr(String label, ModConfigSpec.ConfigValue<String> val) {
        String cur = val.get() == null ? "" : val.get();
        String preview = cur.isEmpty() ? "(空欄)" : (cur.length() > 32 ? cur.substring(0, 32) + "..." : cur);
        entries.add(new SlotEntry(
                Items.PAPER,
                "&b" + label,
                List.of("&7現在値: &f" + preview, "&a▶ クリックしてチャット入力で変更 (noneで空欄)"),
                () -> AdminConfigInputManager.getInstance().beginStringEdit(viewer, label, val, category)
        ));
    }

    private void populate(SimpleContainer container) {
        ItemStack filler = createButton(Items.GRAY_STAINED_GLASS_PANE, "&8 ", List.of());
        for (int i = 0; i < 54; i++) {
            container.setItem(i, filler.copy());
        }
        for (int i = 0; i < Math.min(45, entries.size()); i++) {
            SlotEntry e = entries.get(i);
            container.setItem(i, createButton(e.icon(), e.title(), e.lore()));
        }
        container.setItem(45, createButton(
                Items.ARROW,
                category == Category.HOME ? "&e&l◀ 交流会メニューへ戻る" : "&e&l◀ カテゴリ一覧へ戻る",
                List.of()
        ));
        container.setItem(49, createButton(Items.OAK_DOOR, "&7&l閉じる", List.of()));
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public void clicked(int slotId, int button, ClickType clickType, Player player) {
        if (slotId >= 0 && slotId < 54 && (clickType == ClickType.PICKUP || clickType == ClickType.QUICK_MOVE)) {
            if (!viewer.hasPermissions(2)) {
                viewer.closeContainer();
                return;
            }
            if (slotId == 45) {
                clickSound();
                if (category == Category.HOME) {
                    EventStartManager.getInstance().openMenu(viewer);
                } else {
                    open(viewer, Category.HOME);
                }
            } else if (slotId == 49) {
                clickSound();
                viewer.closeContainer();
            } else if (slotId < entries.size()) {
                clickSound();
                entries.get(slotId).onClick().run();
            }
        }
        broadcastFullState();
    }

    private void clickSound() {
        viewer.playNotifySound(SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.MASTER, 0.7f, 1.0f);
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
