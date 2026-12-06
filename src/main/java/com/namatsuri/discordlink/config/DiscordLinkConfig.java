package com.namatsuri.discordlink.config;

import net.neoforged.neoforge.common.ModConfigSpec;
import org.apache.commons.lang3.tuple.Pair;

import java.util.List;

/**
 * サーバー側専用 Discord連携MOD の設定定義。
 * config/namatsuri_discord-common.toml として保存されます。
 */
public final class DiscordLinkConfig {
    public static final DiscordLinkConfig INSTANCE;
    public static final ModConfigSpec SPEC;

    static {
        Pair<DiscordLinkConfig, ModConfigSpec> pair = new ModConfigSpec.Builder().configure(DiscordLinkConfig::new);
        INSTANCE = pair.getLeft();
        SPEC = pair.getRight();
    }

    // [discord]
    public final ModConfigSpec.ConfigValue<String> botToken;
    public final ModConfigSpec.ConfigValue<String> defaultChannelId;
    public final ModConfigSpec.IntValue requestTimeoutSeconds;

    // [chat]
    public final ModConfigSpec.BooleanValue chatEnabled;
    public final ModConfigSpec.ConfigValue<String> chatChannelId;
    public final ModConfigSpec.BooleanValue mcToDiscord;
    public final ModConfigSpec.BooleanValue discordToMc;
    public final ModConfigSpec.ConfigValue<String> mcToDiscordFormat;
    public final ModConfigSpec.ConfigValue<String> discordToMcFormat;
    public final ModConfigSpec.BooleanValue ignoreBotMessages;
    public final ModConfigSpec.BooleanValue allowMentions;
    public final ModConfigSpec.BooleanValue sendJoinLeaveMessages;
    public final ModConfigSpec.ConfigValue<String> joinMessageFormat;
    public final ModConfigSpec.ConfigValue<String> leaveMessageFormat;
    public final ModConfigSpec.ConfigValue<String> joinEmbedTitle;
    public final ModConfigSpec.ConfigValue<String> leaveEmbedTitle;
    public final ModConfigSpec.ConfigValue<String> joinEmbedColor;
    public final ModConfigSpec.ConfigValue<String> leaveEmbedColor;
    public final ModConfigSpec.ConfigValue<String> skinHeadUrlTemplate;

    // [status_embed]
    public final ModConfigSpec.BooleanValue statusEnabled;
    public final ModConfigSpec.ConfigValue<String> statusChannelId;
    public final ModConfigSpec.ConfigValue<String> statusMessageId;
    public final ModConfigSpec.ConfigValue<String> statusServerName;
    public final ModConfigSpec.ConfigValue<String> statusOnlineTitle;
    public final ModConfigSpec.ConfigValue<String> statusOfflineTitle;
    public final ModConfigSpec.ConfigValue<String> statusOnlineDescription;
    public final ModConfigSpec.ConfigValue<String> statusOfflineDescription;
    public final ModConfigSpec.ConfigValue<String> statusOnlineColor;
    public final ModConfigSpec.ConfigValue<String> statusOfflineColor;
    public final ModConfigSpec.ConfigValue<String> statusFieldLabel;
    public final ModConfigSpec.ConfigValue<String> statusOnlineValue;
    public final ModConfigSpec.ConfigValue<String> statusOfflineValue;
    public final ModConfigSpec.ConfigValue<String> statusPlayersFieldLabel;
    public final ModConfigSpec.ConfigValue<String> statusPlayersValueFormat;
    public final ModConfigSpec.BooleanValue statusShowPlayerList;
    public final ModConfigSpec.ConfigValue<String> statusPlayerListFieldLabel;
    public final ModConfigSpec.ConfigValue<String> statusFooterText;
    public final ModConfigSpec.BooleanValue statusShowTimestamp;
    public final ModConfigSpec.IntValue statusUpdateIntervalSeconds;

    // [startup_embed]
    public final ModConfigSpec.BooleanValue startupEnabled;
    public final ModConfigSpec.ConfigValue<String> startupChannelId;
    public final ModConfigSpec.ConfigValue<String> startupContent;
    public final ModConfigSpec.ConfigValue<String> startupTitle;
    public final ModConfigSpec.ConfigValue<String> startupDescription;
    public final ModConfigSpec.ConfigValue<String> startupColor;
    public final ModConfigSpec.ConfigValue<String> startupUrl;
    public final ModConfigSpec.ConfigValue<String> startupAuthorName;
    public final ModConfigSpec.ConfigValue<String> startupAuthorIconUrl;
    public final ModConfigSpec.ConfigValue<String> startupThumbnailUrl;
    public final ModConfigSpec.ConfigValue<String> startupImageUrl;
    public final ModConfigSpec.ConfigValue<String> startupFooterText;
    public final ModConfigSpec.ConfigValue<String> startupFooterIconUrl;
    public final ModConfigSpec.BooleanValue startupShowTimestamp;
    public final ModConfigSpec.ConfigValue<List<? extends String>> startupFields;

    // [start]
    public final ModConfigSpec.ConfigValue<String> startTitle;
    public final ModConfigSpec.ConfigValue<String> startSubtitle;
    public final ModConfigSpec.ConfigValue<String> startVanillaTitle;
    public final ModConfigSpec.ConfigValue<String> startVanillaSubtitle;
    public final ModConfigSpec.BooleanValue startOpenModeSelectOnJoin;
    public final ModConfigSpec.IntValue startTitleFadeInTicks;
    public final ModConfigSpec.IntValue startTitleStayTicks;
    public final ModConfigSpec.IntValue startTitleFadeOutTicks;
    public final ModConfigSpec.BooleanValue startPlaySound;
    public final ModConfigSpec.BooleanValue startHudBossBarEnabled;
    public final ModConfigSpec.ConfigValue<String> startHudBossBarText;
    public final ModConfigSpec.ConfigValue<String> startHudBossBarColor;
    public final ModConfigSpec.ConfigValue<String> startHudBossBarOverlay;
    public final ModConfigSpec.BooleanValue startHudSidebarEnabled;
    public final ModConfigSpec.ConfigValue<String> startHudSidebarTitle;
    public final ModConfigSpec.ConfigValue<List<? extends String>> startHudSidebarLines;
    public final ModConfigSpec.IntValue startTpMaxAttempts;
    public final ModConfigSpec.IntValue startTpMinSpacingBlocks;
    public final ModConfigSpec.IntValue startTpSafeYScanPadding;
    public final ModConfigSpec.IntValue startTpMinSurfaceY;
    public final ModConfigSpec.BooleanValue startTpGiveBriefResistance;
    public final ModConfigSpec.IntValue startDayBoundaryHourJst;
    public final ModConfigSpec.ConfigValue<List<? extends String>> startTpExcludedPlayers;
    public final ModConfigSpec.ConfigValue<String> startChestMenuTitle;
    public final ModConfigSpec.ConfigValue<List<? extends String>> startChestMenuGuideLines;

    // [welcome]
    public final ModConfigSpec.BooleanValue welcomeEnabled;
    public final ModConfigSpec.BooleanValue welcomeSuppressVanillaJoinLeave;
    public final ModConfigSpec.ConfigValue<String> welcomeJoinBroadcastFormat;
    public final ModConfigSpec.ConfigValue<String> welcomeFirstJoinBroadcastFormat;
    public final ModConfigSpec.ConfigValue<String> welcomeLeaveBroadcastFormat;
    public final ModConfigSpec.BooleanValue welcomePersonalEnabled;
    public final ModConfigSpec.ConfigValue<List<? extends String>> welcomePersonalLines;
    public final ModConfigSpec.ConfigValue<List<? extends String>> welcomePersonalFirstJoinLines;
    public final ModConfigSpec.BooleanValue welcomePlayJoinSound;

    // [tab]
    public final ModConfigSpec.BooleanValue tabEnabled;
    public final ModConfigSpec.IntValue tabUpdateIntervalTicks;
    public final ModConfigSpec.ConfigValue<List<? extends String>> tabHeaderLines;
    public final ModConfigSpec.ConfigValue<List<? extends String>> tabFooterLines;
    public final ModConfigSpec.ConfigValue<String> tabPingDisplayMode;
    public final ModConfigSpec.ConfigValue<String> tabPingSuffixFormat;
    public final ModConfigSpec.IntValue tabPingGoodThresholdMs;
    public final ModConfigSpec.IntValue tabPingWarnThresholdMs;
    public final ModConfigSpec.ConfigValue<String> tabOpPrefix;
    public final ModConfigSpec.ConfigValue<String> tabOpSuffix;
    public final ModConfigSpec.ConfigValue<String> tabDefaultPrefix;
    public final ModConfigSpec.ConfigValue<String> tabDefaultSuffix;
    public final ModConfigSpec.BooleanValue tabSortOpFirst;
    public final ModConfigSpec.BooleanValue tabOverrideExistingTeams;

    // [visual_bridge]
    public final ModConfigSpec.BooleanValue visualBridgeEnabled;
    public final ModConfigSpec.BooleanValue visualBridgeHideVanillaHudForModdedClients;
    public final ModConfigSpec.ConfigValue<String> visualBridgeAccentColorHex;
    public final ModConfigSpec.IntValue visualBridgeStartBannerDurationTicks;
    public final ModConfigSpec.IntValue visualBridgeWelcomeToastDurationTicks;
    public final ModConfigSpec.IntValue visualBridgeTeleportFlashDurationTicks;

    // [analytics]
    public final ModConfigSpec.BooleanValue analyticsEnabled;
    public final ModConfigSpec.ConfigValue<String> analyticsHost;
    public final ModConfigSpec.IntValue analyticsPort;
    public final ModConfigSpec.IntValue analyticsSampleIntervalSeconds;
    public final ModConfigSpec.IntValue analyticsHistorySize;

    // [boss_event]
    public final ModConfigSpec.BooleanValue bossEventShowBossBarToRecordingMode;
    public final ModConfigSpec.ConfigValue<String> bossEventWaitingBossBarText;
    public final ModConfigSpec.ConfigValue<String> bossEventBattleBossBarText;
    public final ModConfigSpec.BooleanValue bossEventDarkenScreen;

    // [ime]
    public final ModConfigSpec.BooleanValue imeEnabled;
    public final ModConfigSpec.BooleanValue imeKanjiEnabled;
    public final ModConfigSpec.ConfigValue<String> imeDisplayMode;
    public final ModConfigSpec.ConfigValue<String> imeInlineFormat;
    public final ModConfigSpec.ConfigValue<String> imeHoverTextFormat;
    public final ModConfigSpec.ConfigValue<String> imeDiscordFormat;
    public final ModConfigSpec.ConfigValue<String> imeBypassPrefix;
    public final ModConfigSpec.IntValue imeTimeoutMs;

    // [home]
    public final ModConfigSpec.IntValue homeTeleportCooldownSeconds;
    public final ModConfigSpec.IntValue homeSafeSearchRadius;
    public final ModConfigSpec.BooleanValue homeGiveBriefResistance;

    // [sleep_vote]
    public final ModConfigSpec.BooleanValue sleepVoteEnabled;
    public final ModConfigSpec.IntValue sleepVoteDurationSeconds;
    public final ModConfigSpec.IntValue sleepVoteInstantPassPercentage;
    public final ModConfigSpec.IntValue sleepVoteCooldownSeconds;
    public final ModConfigSpec.BooleanValue sleepVoteExcludeOpsFromTotal;

    // [mowzies_compat]
    public final ModConfigSpec.BooleanValue mowziesDisableMaskPlayerAttack;
    public final ModConfigSpec.BooleanValue mowziesShareBossAdvancements;
    public final ModConfigSpec.IntValue mowziesAdvancementShareRadius;

    // [private_chest]
    public final ModConfigSpec.BooleanValue privateChestEnabled;
    public final ModConfigSpec.IntValue privateChestMaxSlotsPerPlayer;
    public final ModConfigSpec.BooleanValue privateChestBlockCarryOn;

    // [checkpoint]
    public final ModConfigSpec.BooleanValue checkpointOnlyDuringBossEvent;
    public final ModConfigSpec.BooleanValue checkpointUpdateBossRespawn;

    // [gameplay]
    public final ModConfigSpec.BooleanValue sitEnabled;
    public final ModConfigSpec.BooleanValue preventFarmlandTrample;

    private DiscordLinkConfig(ModConfigSpec.Builder builder) {
        builder.comment("Discord Bot 基本設定").push("discord");
        botToken = builder
                .comment("Discord Bot のトークン（必須）")
                .define("botToken", "");
        defaultChannelId = builder
                .comment("各機能でチャンネルIDが未指定の場合に使用されるデフォルトのチャンネルID")
                .define("defaultChannelId", "");
        requestTimeoutSeconds = builder
                .comment("Discord API リクエストのタイムアウト秒数 (3〜60)")
                .defineInRange("requestTimeoutSeconds", 10, 3, 60);
        builder.pop();

        builder.comment("連携チャット設定（デフォルトは無効）").push("chat");
        chatEnabled = builder
                .comment("連携チャットを有効にするか（デフォルト: false）")
                .define("enabled", false);
        chatChannelId = builder
                .comment("連携チャット用チャンネルID（空欄時は discord.defaultChannelId を使用）")
                .define("channelId", "");
        mcToDiscord = builder
                .comment("Minecraft → Discord へチャットを送信するか")
                .define("mcToDiscord", true);
        discordToMc = builder
                .comment("Discord → Minecraft へチャットを送信するか（有効時は Discord Developer Portal で Message Content Intent をONにしてください）")
                .define("discordToMc", true);
        mcToDiscordFormat = builder
                .comment("Minecraft → Discord の送信フォーマット。{player}, {message} が使用可能")
                .define("mcToDiscordFormat", "**<{player}>** {message}");
        discordToMcFormat = builder
                .comment("Discord → Minecraft の送信フォーマット。&カラーコード、{user}, {username}, {message} が使用可能")
                .define("discordToMcFormat", "&9[Discord]&r <&b{user}&r> {message}");
        ignoreBotMessages = builder
                .comment("Discord 側の他 Bot のメッセージを無視するか")
                .define("ignoreBotMessages", true);
        allowMentions = builder
                .comment("Minecraft からのメッセージで Discord メンション(@everyone等)を許可するか")
                .define("allowMentions", false);
        sendJoinLeaveMessages = builder
                .comment("プレイヤーの参加・退出メッセージを連携チャットに送信するか")
                .define("sendJoinLeaveMessages", false);
        joinMessageFormat = builder
                .comment("参加メッセージのフォーマット。{player} が使用可能")
                .define("joinMessageFormat", "➕ **{player}** がサーバーに参加しました");
        leaveMessageFormat = builder
                .comment("退出メッセージのフォーマット。{player}, {online}, {max} が使用可能")
                .define("leaveMessageFormat", "➖ **{player}** がサーバーから退出しました");
        joinEmbedTitle = builder
                .comment("参加通知 Embed のタイトル")
                .define("joinEmbedTitle", "プレイヤー参加");
        leaveEmbedTitle = builder
                .comment("退出通知 Embed のタイトル")
                .define("leaveEmbedTitle", "プレイヤー退出");
        joinEmbedColor = builder
                .comment("参加通知 Embed のカラー（16進数 #RRGGBB）")
                .define("joinEmbedColor", "#57F287");
        leaveEmbedColor = builder
                .comment("退出通知 Embed のカラー（16進数 #RRGGBB）")
                .define("leaveEmbedColor", "#ED4245");
        skinHeadUrlTemplate = builder
                .comment("SkinHead 画像URLテンプレート。{uuid}, {uuid_nodash}, {player} が使用可能")
                .define("skinHeadUrlTemplate", "https://mc-heads.net/avatar/{uuid}/128");
        builder.pop();

        builder.comment("サーバーステータス Embed 設定（オンライン / オフライン / 参加人数）").push("status_embed");
        statusEnabled = builder
                .comment("ステータス Embed の自動送信・更新を有効にするか")
                .define("enabled", true);
        statusChannelId = builder
                .comment("ステータス Embed を表示するチャンネルID（空欄時は discord.defaultChannelId を使用）")
                .define("channelId", "");
        statusMessageId = builder
                .comment("更新対象のメッセージID（空欄時は初回送信後に自動保存して継続更新します）")
                .define("messageId", "");
        statusServerName = builder
                .comment("Embed 内で {server_name} として使われるサーバー名")
                .define("serverName", "Minecraft Server");
        statusOnlineTitle = builder
                .comment("オンライン時の Embed タイトル")
                .define("onlineTitle", "{server_name} - オンライン");
        statusOfflineTitle = builder
                .comment("オフライン時の Embed タイトル")
                .define("offlineTitle", "{server_name} - オフライン");
        statusOnlineDescription = builder
                .comment("オンライン時の Embed 説明文")
                .define("onlineDescription", "サーバーは現在稼働中です。");
        statusOfflineDescription = builder
                .comment("オフライン時の Embed 説明文")
                .define("offlineDescription", "サーバーは現在停止しています。");
        statusOnlineColor = builder
                .comment("オンライン時の Embed カラー（16進数 #RRGGBB）")
                .define("onlineColor", "#57F287");
        statusOfflineColor = builder
                .comment("オフライン時の Embed カラー（16進数 #RRGGBB）")
                .define("offlineColor", "#ED4245");
        statusFieldLabel = builder
                .comment("ステータス項目のフィールド名")
                .define("statusFieldLabel", "ステータス");
        statusOnlineValue = builder
                .comment("オンライン時のステータス表示値")
                .define("onlineStatusValue", "🟢 オンライン");
        statusOfflineValue = builder
                .comment("オフライン時のステータス表示値")
                .define("offlineStatusValue", "🔴 オフライン");
        statusPlayersFieldLabel = builder
                .comment("参加人数項目のフィールド名")
                .define("playersFieldLabel", "参加人数");
        statusPlayersValueFormat = builder
                .comment("参加人数項目の表示フォーマット。{online}, {max} が使用可能")
                .define("playersValueFormat", "{online} / {max}");
        statusShowPlayerList = builder
                .comment("オンライン時に参加中のプレイヤー名一覧を Embed に表示するか")
                .define("showPlayerList", true);
        statusPlayerListFieldLabel = builder
                .comment("プレイヤー一覧項目のフィールド名")
                .define("playerListFieldLabel", "参加中のプレイヤー");
        statusFooterText = builder
                .comment("ステータス Embed のフッターテキスト")
                .define("footerText", "最終更新");
        statusShowTimestamp = builder
                .comment("ステータス Embed に更新時刻のタイムスタンプを表示するか")
                .define("showTimestamp", true);
        statusUpdateIntervalSeconds = builder
                .comment("定期更新の間隔（秒、10〜3600）")
                .defineInRange("updateIntervalSeconds", 60, 10, 3600);
        builder.pop();

        builder.comment("サーバー起動時に送信するカスタム Embed 設定").push("startup_embed");
        startupEnabled = builder
                .comment("サーバー起動時にカスタム Embed を送信するか")
                .define("enabled", true);
        startupChannelId = builder
                .comment("起動時 Embed の送信先チャンネルID（空欄時は discord.defaultChannelId を使用）")
                .define("channelId", "");
        startupContent = builder
                .comment("Embed の上に添える通常メッセージ本文（任意・メンション等に使用可能）")
                .define("content", "");
        startupTitle = builder
                .comment("起動時 Embed のタイトル")
                .define("title", "サーバーが起動しました！");
        startupDescription = builder
                .comment("起動時 Embed の説明文。{server_name}, {mc_version}, {online}, {max} が使用可能")
                .define("description", "Minecraftサーバーがオンラインになりました。みなさんの参加をお待ちしています！");
        startupColor = builder
                .comment("起動時 Embed のカラー（16進数 #RRGGBB）")
                .define("color", "#5865F2");
        startupUrl = builder
                .comment("タイトルに設定するリンクURL（空欄時はリンクなし）")
                .define("url", "");
        startupAuthorName = builder
                .comment("Author 名（空欄時は非表示）")
                .define("authorName", "");
        startupAuthorIconUrl = builder
                .comment("Author アイコンURL（任意）")
                .define("authorIconUrl", "");
        startupThumbnailUrl = builder
                .comment("サムネイル画像URL（右上に小さく表示、任意）")
                .define("thumbnailUrl", "");
        startupImageUrl = builder
                .comment("メイン画像URL（下部に大きく表示、任意）")
                .define("imageUrl", "");
        startupFooterText = builder
                .comment("フッターテキスト（空欄時は非表示）")
                .define("footerText", "Namatsuri Discord Link");
        startupFooterIconUrl = builder
                .comment("フッターアイコンURL（任意）")
                .define("footerIconUrl", "");
        startupShowTimestamp = builder
                .comment("起動時刻のタイムスタンプを表示するか")
                .define("showTimestamp", true);
        startupFields = builder
                .comment("カスタムフィールド一覧。\"名前|値|inline(true/false)\" 形式で指定（例: \"バージョン|{mc_version}|true\"）")
                .defineListAllowEmpty("fields", List.of(), o -> o instanceof String);
        builder.pop();

        builder.comment("/start コマンド・イベントHUD・ランダムTP・補助チェストUI設定").push("start");
        startTitle = builder
                .comment("/event start 実行時に表示するメインタイトル（クライアントMOD向け）")
                .define("title", "&6&lようこそ　マイクラ交流会へ！");
        startSubtitle = builder
                .comment("/event start 実行時に表示するサブタイトル（クライアントMOD向け）")
                .define("subtitle", "&eみんなと一緒に楽しもう！");
        startVanillaTitle = builder
                .comment("バニラクライアント向けのメインタイトル（見切れ防止のため短め推奨）")
                .define("vanillaTitle", "&6&lようこそ！");
        startVanillaSubtitle = builder
                .comment("バニラクライアント向けのサブタイトル")
                .define("vanillaSubtitle", "&eマイクラ交流会へ！");
        startOpenModeSelectOnJoin = builder
                .comment("入鯖時に撮影モード／参加者モードの選択UIを自動で開くか")
                .define("openModeSelectOnJoin", true);
        startTitleFadeInTicks = builder
                .comment("タイトルのフェードイン時間 (tick)")
                .defineInRange("titleFadeInTicks", 10, 0, 200);
        startTitleStayTicks = builder
                .comment("タイトルの表示維持時間 (tick)")
                .defineInRange("titleStayTicks", 70, 10, 600);
        startTitleFadeOutTicks = builder
                .comment("タイトルのフェードアウト時間 (tick)")
                .defineInRange("titleFadeOutTicks", 20, 0, 200);
        startPlaySound = builder
                .comment("/start 実行時に効果音を鳴らすか")
                .define("playStartSound", true);
        startHudBossBarEnabled = builder
                .comment("イベント開催中に画面上部のボスバーHUDを表示するか")
                .define("hudBossBarEnabled", true);
        startHudBossBarText = builder
                .comment("ボスバーHUDの表示テキスト。{online}, {max} が使用可能")
                .define("hudBossBarText", "&6&lマイクラ交流会 開催中！ &7| &f参加: &a{online}人");
        startHudBossBarColor = builder
                .comment("ボスバーの色 (PINK, BLUE, RED, GREEN, YELLOW, PURPLE, WHITE)")
                .define("hudBossBarColor", "YELLOW");
        startHudBossBarOverlay = builder
                .comment("ボスバーのスタイル (PROGRESS, NOTCHED_6, NOTCHED_10, NOTCHED_12, NOTCHED_20)")
                .define("hudBossBarOverlay", "PROGRESS");
        startHudSidebarEnabled = builder
                .comment("イベント開催中に右側サイドバーHUDを表示するか")
                .define("hudSidebarEnabled", true);
        startHudSidebarTitle = builder
                .comment("サイドバーHUDのタイトル")
                .define("hudSidebarTitle", "&6&l★ マイクラ交流会 ★");
        startHudSidebarLines = builder
                .comment("サイドバーHUDの各行。{online}, {max} が使用可能")
                .defineListAllowEmpty("hudSidebarLines", List.of(
                        "&7━━━━━━━━━━━━",
                        "&e状態: &a開催中",
                        "&e参加人数: &f{online} / {max}",
                        "&7━━━━━━━━━━━━"
                ), o -> o instanceof String);
        startTpMaxAttempts = builder
                .comment("ランダムTPの安全地点探索の最大試行回数")
                .defineInRange("tpMaxAttempts", 64, 8, 512);
        startTpMinSpacingBlocks = builder
                .comment("一斉TP時に他プレイヤーと離す優先最小距離（ブロック）")
                .defineInRange("tpMinSpacingBlocks", 4, 0, 64);
        startTpSafeYScanPadding = builder
                .comment("Pos1/Pos2のY座標が同じ場合に上下スキャンする高さ範囲")
                .defineInRange("tpSafeYScanPadding", 32, 4, 128);
        startTpMinSurfaceY = builder
                .comment("ランダムTPの最低地上Y座標（デフォルト: 62）")
                .defineInRange("tpMinSurfaceY", 62, -64, 319);
        startTpGiveBriefResistance = builder
                .comment("ランダムTP直後に短時間（5秒）の耐性エフェクトを付与するか")
                .define("tpGiveBriefResistance", true);
        startDayBoundaryHourJst = builder
                .comment("「今日」の初参加日・参加日判定が切り替わるJST時刻 (0〜23、デフォルト: 深夜4時)")
                .defineInRange("dayBoundaryHourJst", 4, 0, 23);
        startTpExcludedPlayers = builder
                .comment("いかなる時もランダムTPを行わないプレイヤー名またはUUID一覧")
                .defineListAllowEmpty("tpExcludedPlayers", List.of(), o -> o instanceof String);
        startChestMenuTitle = builder
                .comment("/event menu で開くチェストUIのタイトル")
                .define("chestMenuTitle", "&6&lマイクラ交流会 メニュー");
        startChestMenuGuideLines = builder
                .comment("チェストUIの「交流会ルール」ボタン押下時に表示するメッセージ")
                .defineListAllowEmpty("chestMenuGuideLines", List.of(
                        "&c&l=== 交流会ルール（禁止行為） ===",
                        "&f• &e『荒らし・窃盗・暴言等』",
                        "&f• &e『個人情報の詮索・外部公開』",
                        "&f• &e『無許可のPvP』",
                        "&f• &e『グリッチやバグによる行為』",
                        "&f• &e『マウント取り、指示厨、ストーカー等』",
                        "&7ルールを守って楽しく交流しましょう！"
                ), o -> o instanceof String);
        builder.pop();

        builder.comment("入室・退室 Welcome / Goodbye メッセージ設定").push("welcome");
        welcomeEnabled = builder
                .comment("カスタム Welcome / Goodbye メッセージを有効にするか")
                .define("enabled", true);
        welcomeSuppressVanillaJoinLeave = builder
                .comment("バニラ標準の黄色い参加・退出通知を無効化するか")
                .define("suppressVanillaJoinLeave", true);
        welcomeJoinBroadcastFormat = builder
                .comment("通常参加時の全体チャット通知。{player}, {online}, {max} が使用可能")
                .define("joinBroadcastFormat", "&a[+] &e{player} &fがマイクラ交流会に参加しました！ &7({online}/{max})");
        welcomeFirstJoinBroadcastFormat = builder
                .comment("初参加時の全体チャット通知。空欄時は通常参加フォーマットを使用")
                .define("firstJoinBroadcastFormat", "&6&l[初参加] &e{player} &fが初めてマイクラ交流会に参加しました！ようこそ！ &7({online}/{max})");
        welcomeLeaveBroadcastFormat = builder
                .comment("退出時の全体チャット通知。{player}, {online}, {max} が使用可能")
                .define("leaveBroadcastFormat", "&c[-] &7{player} がサーバーから退出しました。 &7({online}/{max})");
        welcomePersonalEnabled = builder
                .comment("入室者本人へ個別のウェルカム案内を送信するか")
                .define("personalWelcomeEnabled", true);
        welcomePersonalLines = builder
                .comment("通常入室時に本人へ送信する案内メッセージ")
                .defineListAllowEmpty("personalWelcomeLines", List.of(
                        "&6━━━━━━━━━━━━━━━━━━━━━━━━",
                        "&e&lようこそ、{player} さん！",
                        "&f現在 &a{online}人 &fが参加中です。&7/event mode &fで参加モードをいつでも切替できます。",
                        "&6━━━━━━━━━━━━━━━━━━━━━━━━"
                ), o -> o instanceof String);
        welcomePersonalFirstJoinLines = builder
                .comment("初参加時に本人へ送信する案内メッセージ")
                .defineListAllowEmpty("personalFirstJoinLines", List.of(
                        "&6━━━━━━━━━━━━━━━━━━━━━━━━",
                        "&6&l初参加ようこそ、{player} さん！",
                        "&fマイクラ交流会へようこそ！&7/event mode &fで参加モードをいつでも切替できます。",
                        "&6━━━━━━━━━━━━━━━━━━━━━━━━"
                ), o -> o instanceof String);
        welcomePlayJoinSound = builder
                .comment("入室時に本人へ効果音を鳴らすか")
                .define("playJoinSound", true);
        builder.pop();

        builder.comment("TABリストカスタマイズ設定 (NEZNAMY/TAB 参考)").push("tab");
        tabEnabled = builder
                .comment("TABリストのカスタマイズを有効にするか")
                .define("enabled", true);
        tabUpdateIntervalTicks = builder
                .comment("TABリストの更新間隔 (tick, 20tick = 1秒)")
                .defineInRange("updateIntervalTicks", 20, 5, 200);
        tabHeaderLines = builder
                .comment("TABリスト上部の見出し。{online}, {max}, {ping}, {ping_colored}, {tps}, {mspt}, {player}, {world}, {server_name}, {time} が使用可能")
                .defineListAllowEmpty("headerLines", List.of(
                        "&#FFD700&l★ マイクラ交流会 サーバー ★",
                        "&7オンライン: &a{online}&7/&f{max} &8| &7TPS: &b{tps}",
                        ""
                ), o -> o instanceof String);
        tabFooterLines = builder
                .comment("TABリスト下部の見出し")
                .defineListAllowEmpty("footerLines", List.of(
                        "",
                        "&7あなたのPing: {ping_colored} &8| &7時刻: &f{time}",
                        "&e楽しく交流しよう！"
                ), o -> o instanceof String);
        tabPingDisplayMode = builder
                .comment("Ping表示方式: SUFFIX (名前横), LIST_OBJECTIVE (右端数値), BOTH (両方), NONE (非表示)")
                .define("pingDisplayMode", "SUFFIX");
        tabPingSuffixFormat = builder
                .comment("SUFFIX/BOTHモード時に名前末尾へ付与するPing書式。{ping}, {ping_colored} が使用可能")
                .define("pingSuffixFormat", " &7[{ping_colored}&7]");
        tabPingGoodThresholdMs = builder
                .comment("Ping良好（緑色）のしきい値 (ms)")
                .defineInRange("pingGoodThresholdMs", 80, 10, 500);
        tabPingWarnThresholdMs = builder
                .comment("Ping注意（黄色）のしきい値 (ms)。これ以上は赤色")
                .defineInRange("pingWarnThresholdMs", 150, 20, 2000);
        tabOpPrefix = builder
                .comment("OP（運営）のプレフィックス")
                .define("opPrefix", "&6[運営] ");
        tabOpSuffix = builder
                .comment("OP（運営）のサフィックス")
                .define("opSuffix", "");
        tabDefaultPrefix = builder
                .comment("一般参加者のプレフィックス")
                .define("defaultPrefix", "&a[参加者] ");
        tabDefaultSuffix = builder
                .comment("一般参加者のサフィックス")
                .define("defaultSuffix", "");
        tabSortOpFirst = builder
                .comment("TABリストでOP（運営）を最上部にソートするか")
                .define("sortOpFirst", true);
        tabOverrideExistingTeams = builder
                .comment("既に他MOD/バニラのチームに所属しているプレイヤーのチームも上書きするか")
                .define("overrideExistingTeams", false);
        builder.pop();

        builder.comment("クライアント側ビジュアルMOD連携設定 (namatsuri_visual_client)").push("visual_bridge");
        visualBridgeEnabled = builder
                .comment("クライアント側ビジュアルMOD導入者へ演出トリガーパケットを送信するか")
                .define("enabled", true);
        visualBridgeHideVanillaHudForModdedClients = builder
                .comment("クライアント側ビジュアルMOD導入者には重複するバニラTitle/BossBar/Sidebarを非表示にするか")
                .define("hideVanillaHudForModdedClients", true);
        visualBridgeAccentColorHex = builder
                .comment("クライアント側ビジュアル演出のアクセントカラー (#RRGGBB)")
                .define("accentColorHex", "#FFD700");
        visualBridgeStartBannerDurationTicks = builder
                .comment("/start 演出バナーの表示時間 (tick)")
                .defineInRange("startBannerDurationTicks", 100, 20, 400);
        visualBridgeWelcomeToastDurationTicks = builder
                .comment("入室ウェルカムトーストの表示時間 (tick)")
                .defineInRange("welcomeToastDurationTicks", 80, 20, 300);
        visualBridgeTeleportFlashDurationTicks = builder
                .comment("ランダムTPフラッシュ演出時間 (tick)")
                .defineInRange("teleportFlashDurationTicks", 24, 5, 100);
        builder.pop();

        builder.comment("ローカルWebアナリティクス設定 (サーバー専用・軽量設計)").push("analytics");
        analyticsEnabled = builder
                .comment("ローカルWebアナリティクスサーバーを有効にするか")
                .define("enabled", true);
        analyticsHost = builder
                .comment("バインドするホストアドレス（ローカル専用のため 127.0.0.1 推奨）")
                .define("host", "127.0.0.1");
        analyticsPort = builder
                .comment("Webダッシュボードのポート番号 (1024〜65535)")
                .defineInRange("port", 8085, 1024, 65535);
        analyticsSampleIntervalSeconds = builder
                .comment("統計サンプリング間隔（秒、1〜60。大きいほど負荷が軽くなります）")
                .defineInRange("sampleIntervalSeconds", 5, 1, 60);
        analyticsHistorySize = builder
                .comment("メモリ上に保持する時系列グラフのデータ点数 (30〜2880)")
                .defineInRange("historySize", 360, 30, 2880);
        builder.pop();

        builder.comment("緊急ボスイベント設定 (サーバー専用)").push("boss_event");
        bossEventShowBossBarToRecordingMode = builder
                .comment("緊急ボスイベント中のボスバーを撮影モードのプレイヤーにも表示するか")
                .define("showBossBarToRecordingMode", true);
        bossEventWaitingBossBarText = builder
                .comment("ボスイベント待機・準備中のボスバー表示テキスト")
                .define("waitingBossBarText", "&4&l⚠ 現在、緊急ボスイベント中 ⚠");
        bossEventBattleBossBarText = builder
                .comment("強敵ボス戦イベント中のボスバー表示テキスト")
                .define("battleBossBarText", "&4&l⚠ 強敵ボス戦イベント ⚠ &7— &c造られた戦士、フェラス");
        bossEventDarkenScreen = builder
                .comment("強敵ボス戦イベント中にバニラボスバーの暗転演出を有効にするか（負荷ゼロ）")
                .define("darkenScreen", true);
        builder.pop();

        builder.comment("ローマ字→ひらがな→漢字変換 (Google IME) 設定").push("ime");
        imeEnabled = builder
                .comment("ローマ字入力のひらがな変換を有効にするか（デフォルト: true）")
                .define("enabled", true);
        imeKanjiEnabled = builder
                .comment("Google IME を使用した漢字変換を有効にするか（デフォルト: true）")
                .define("kanjiEnabled", true);
        imeDisplayMode = builder
                .comment("チャット表示形式: BOTH (原文(変換後)+ホバー), INLINE (原文(変換後)のみ), HOVER (変換後のみ+ホバー), CONVERTED_ONLY (変換後のみ)")
                .define("displayMode", "BOTH");
        imeInlineFormat = builder
                .comment("INLINE / BOTH モード時のチャット表示書式。{original}, {converted} が使用可能")
                .define("inlineFormat", "{original}({converted})");
        imeHoverTextFormat = builder
                .comment("HOVER / BOTH モード時のマウスホバー表示書式。{original}, {converted} が使用可能")
                .define("hoverTextFormat", "&7原文: &f{original}\n&a変換: &f{converted}");
        imeDiscordFormat = builder
                .comment("Minecraft → Discord 送信時の変換後テキスト書式。{original}, {converted} が使用可能")
                .define("discordFormat", "{original}({converted})");
        imeBypassPrefix = builder
                .comment("発言の先頭に付けると1回だけ変換をスキップする接頭辞（空欄で無効）")
                .define("bypassPrefix", "#");
        imeTimeoutMs = builder
                .comment("Google IME API のタイムアウト時間 (ミリ秒, 500〜10000)")
                .defineInRange("timeoutMs", 2500, 500, 10000);
        builder.pop();

        builder.comment("共有拠点 (/home) 設定").push("home");
        homeTeleportCooldownSeconds = builder
                .comment("/home テレポートのクールダウン秒数 (0で制限なし)")
                .defineInRange("teleportCooldownSeconds", 0, 0, 3600);
        homeSafeSearchRadius = builder
                .comment("登録地点が埋まっている/浮いている場合に安全な足場を探す水平半径 (ブロック)")
                .defineInRange("safeSearchRadius", 16, 4, 48);
        homeGiveBriefResistance = builder
                .comment("/home テレポート直後に短時間（3秒）の耐性エフェクトを付与するか")
                .define("giveBriefResistance", false);
        builder.pop();

        builder.comment("睡眠・夜スキップ投票設定").push("sleep_vote");
        sleepVoteEnabled = builder
                .comment("ベッド就寝時（人数不足時）およびコマンドによる夜スキップ投票を有効にするか")
                .define("enabled", true);
        sleepVoteDurationSeconds = builder
                .comment("夜スキップ投票の受付時間（秒、10〜300）")
                .defineInRange("voteDurationSeconds", 30, 10, 300);
        sleepVoteInstantPassPercentage = builder
                .comment("この割合(%超)のオーバーワールド参加者が賛成（就寝含む）に達したら制限時間を待たずに即時朝にする (1〜100)")
                .defineInRange("instantPassPercentage", 50, 1, 100);
        sleepVoteCooldownSeconds = builder
                .comment("投票が否決された後の再投票クールダウン秒数 (5〜600)")
                .defineInRange("cooldownSeconds", 60, 5, 600);
        sleepVoteExcludeOpsFromTotal = builder
                .comment("即時可決の母数計算からOP・クリエイティブ・スペクテイターを除外するか")
                .define("excludeOpsFromTotal", true);
        builder.pop();

        builder.comment("Mowzie's Mobs 連携設定").push("mowzies_compat");
        mowziesDisableMaskPlayerAttack = builder
                .comment("umvuthana_mask_misery 関連（仮面召喚・装備モブ）のプレイヤーへの攻撃を完全無効化し敵対MOBのみに反応させるか")
                .define("disableMaskPlayerAttack", true);
        mowziesShareBossAdvancements = builder
                .comment("Mowzie's Mobs のボス討伐時に周辺のプレイヤーも実績（Advancement）を同時解除するか")
                .define("shareBossAdvancements", true);
        mowziesAdvancementShareRadius = builder
                .comment("ボス討伐実績を共有する周囲半径 (ブロック, 8〜512)")
                .defineInRange("advancementShareRadius", 64, 8, 512);
        builder.pop();

        builder.comment("プライベートチェスト設定").push("private_chest");
        privateChestEnabled = builder
                .comment("設置者本人専用プライベートチェスト機能を有効にするか")
                .define("enabled", true);
        privateChestMaxSlotsPerPlayer = builder
                .comment("1人あたりのプライベートチェスト設置上限枠数（ラージチェストは2枠消費）")
                .defineInRange("maxSlotsPerPlayer", 3, 1, 27);
        privateChestBlockCarryOn = builder
                .comment("Carry-On MOD によるプライベートチェストの持ち運びをブロックするか")
                .define("blockCarryOn", true);
        builder.pop();

        builder.comment("アスレチック中間地点 (チェックポイント) 設定").push("checkpoint");
        checkpointOnlyDuringBossEvent = builder
                .comment("チェックポイントの通過・/event cp をボスイベント中（TP後〜終了前）のみ有効にするか")
                .define("onlyDuringBossEvent", true);
        checkpointUpdateBossRespawn = builder
                .comment("ボスイベント中にチェックポイントを通過した際、リスポーン地点をそのチェックポイントへリアルタイム更新するか")
                .define("updateBossRespawn", true);
        builder.pop();

        builder.comment("生活・快適化機能 (Sit / 畑保護) 設定").push("gameplay");
        sitEnabled = builder
                .comment("階段・ハーフブロックに座れる Sit 機能をサーバー全体で有効にするか")
                .define("sitEnabled", true);
        preventFarmlandTrample = builder
                .comment("ジャンプ等による畑（耕地）の踏み荒らしを防止するか")
                .define("preventFarmlandTrample", true);
        builder.pop();
    }

    public static void saveConfig() {
        try {
            if (SPEC.isLoaded()) {
                SPEC.save();
            }
        } catch (Exception ignored) {
        }
    }

    public String getBotToken() {
        return trim(botToken.get());
    }

    public String resolveChatChannelId() {
        return firstNonBlank(chatChannelId.get(), defaultChannelId.get());
    }

    public String resolveStatusChannelId() {
        return firstNonBlank(statusChannelId.get(), defaultChannelId.get());
    }

    public String resolveStartupChannelId() {
        return firstNonBlank(startupChannelId.get(), defaultChannelId.get());
    }

    public static int parseHexColor(String value, int fallback) {
        if (value == null) {
            return fallback;
        }
        String s = value.trim();
        if (s.isEmpty()) {
            return fallback;
        }
        try {
            if (s.startsWith("#")) {
                return Integer.parseInt(s.substring(1), 16) & 0xFFFFFF;
            }
            if (s.startsWith("0x") || s.startsWith("0X")) {
                return Integer.parseInt(s.substring(2), 16) & 0xFFFFFF;
            }
            if (s.length() == 6) {
                return Integer.parseInt(s, 16) & 0xFFFFFF;
            }
            return Integer.parseInt(s) & 0xFFFFFF;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static String firstNonBlank(String primary, String fallback) {
        String p = trim(primary);
        return p.isEmpty() ? trim(fallback) : p;
    }

    private static String trim(String value) {
        return value == null ? "" : value.trim();
    }
}
