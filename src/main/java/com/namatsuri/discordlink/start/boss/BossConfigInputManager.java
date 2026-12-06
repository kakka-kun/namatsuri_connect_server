package com.namatsuri.discordlink.start.boss;

import com.namatsuri.discordlink.config.StateStore;
import com.namatsuri.discordlink.util.TextFormatUtil;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.ServerChatEvent;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * チェストGUIからテキスト項目を編集するためのチャット入力待ちマネージャー。
 */
public final class BossConfigInputManager {
    private static final BossConfigInputManager INSTANCE = new BossConfigInputManager();
    private static final long TIMEOUT_MS = 120_000L;
    private static final Pattern PRESET_ID_PATTERN = Pattern.compile("^[a-zA-Z0-9_-]{1,24}$");

    public enum InputField {
        WARNING_MESSAGE("予告文（アリーナTP時）"),
        TEASER_MESSAGE("開始時 匂わせ文（TP前の事前チャット）"),
        PRE_TP_REMINDER_MESSAGE("TP直前 追加匂わせ文（noneで空欄化）"),
        TEASER_DELAY_SECONDS("匂わせ〜TPまでの待機秒数（0〜7200）"),
        REWARD_WINNER_COUNT("報酬抽選の当選人数（1〜200）"),
        BOSS_NAME_TITLE("開始時ボス名（タイトル）"),
        BOSS_SUBTITLE("開始時サブタイトル"),
        PREPARING_STATUS("準備中ステータス名"),
        BATTLE_STATUS("戦闘中ステータス名"),
        WAITING_BOSSBAR("準備中 BossBar名"),
        BATTLE_BOSSBAR("戦闘中 BossBar名"),
        DOOR_TARGET_BLOCK("扉破壊対象ブロックID（または all）"),
        LATE_JOIN_MESSAGE("途中参加観戦メッセージ"),
        NEW_PRESET_NAME("新規プリセット名（英数字・_-）"),
        COPY_PRESET_NAME("複製先プリセット名（英数字・_-）");

        private final String label;

        InputField(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    private record PendingInput(InputField field, long expiresAtMs) {
    }

    private final Map<UUID, PendingInput> pending = new ConcurrentHashMap<>();

    private BossConfigInputManager() {
    }

    public static BossConfigInputManager getInstance() {
        return INSTANCE;
    }

    public void beginInput(ServerPlayer player, InputField field) {
        if (player == null || field == null) {
            return;
        }
        pending.put(player.getUUID(), new PendingInput(field, System.currentTimeMillis() + TIMEOUT_MS));
        player.closeContainer();

        StateStore.BossEventPreset preset = StateStore.getInstance().getActiveBossPreset();
        String current = getCurrentValue(preset, field);

        player.sendSystemMessage(TextFormatUtil.parse("&4[BossConfig] &e" + field.label() + " &fをチャットに入力してください（2分以内）。"));
        if (!current.isEmpty()) {
            Component copyBtn = Component.literal(" [現在値をチャット欄へコピー]")
                    .withStyle(s -> s
                            .withColor(ChatFormatting.AQUA)
                            .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, current))
                            .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal("クリックで現在の値を入力欄にセット"))));
            Component cancelBtn = Component.literal(" [キャンセル]")
                    .withStyle(s -> s
                            .withColor(ChatFormatting.RED)
                            .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, "cancel"))
                            .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal("cancel と送信して中止"))));
            player.sendSystemMessage(TextFormatUtil.parse("&7現在値: &f" + current).append(copyBtn).append(cancelBtn));
        } else {
            player.sendSystemMessage(TextFormatUtil.parse("&7中止する場合は &ccancel &7と送信してください。"));
        }
    }

    public void onPlayerLeave(ServerPlayer player) {
        if (player != null) {
            pending.remove(player.getUUID());
        }
    }

    public boolean handleChatInput(ServerChatEvent event) {
        ServerPlayer player = event.getPlayer();
        if (player == null) {
            return false;
        }
        PendingInput p = pending.get(player.getUUID());
        if (p == null) {
            return false;
        }
        if (System.currentTimeMillis() > p.expiresAtMs()) {
            pending.remove(player.getUUID());
            return false;
        }

        event.setCanceled(true);
        pending.remove(player.getUUID());

        String raw = event.getRawText() == null ? "" : event.getRawText().trim();
        if (raw.equalsIgnoreCase("cancel") || raw.equals("キャンセル")) {
            player.sendSystemMessage(TextFormatUtil.parse("&7[BossConfig] 入力をキャンセルしました。"));
            BossConfigChestMenu.open(player);
            return true;
        }

        StateStore store = StateStore.getInstance();
        StateStore.BossEventPreset preset = store.getActiveBossPreset();

        switch (p.field()) {
            case WARNING_MESSAGE -> preset.warningMessage = raw;
            case TEASER_MESSAGE -> preset.teaserMessage = raw;
            case PRE_TP_REMINDER_MESSAGE -> preset.preTpReminderMessage = "none".equalsIgnoreCase(raw) ? "" : raw;
            case TEASER_DELAY_SECONDS -> {
                try {
                    preset.teaserDelaySeconds = Math.clamp(Integer.parseInt(raw), 0, 7200);
                } catch (NumberFormatException e) {
                    player.sendSystemMessage(TextFormatUtil.parse("&c[BossConfig] 秒数は整数で入力してください（例: 300）。"));
                    BossConfigChestMenu.open(player);
                    return true;
                }
            }
            case REWARD_WINNER_COUNT -> {
                try {
                    preset.rewardWinnerCount = Math.clamp(Integer.parseInt(raw), 1, 200);
                } catch (NumberFormatException e) {
                    player.sendSystemMessage(TextFormatUtil.parse("&c[BossConfig] 当選人数は1以上の整数で入力してください。"));
                    BossConfigChestMenu.open(player);
                    return true;
                }
            }
            case BOSS_NAME_TITLE -> preset.bossNameTitle = raw;
            case BOSS_SUBTITLE -> preset.bossSubtitle = raw;
            case PREPARING_STATUS -> preset.preparingStatusName = raw;
            case BATTLE_STATUS -> preset.battleStatusName = raw;
            case WAITING_BOSSBAR -> preset.waitingBossBarText = raw;
            case BATTLE_BOSSBAR -> preset.battleBossBarText = raw;
            case LATE_JOIN_MESSAGE -> preset.lateJoinSpectatorMessage = raw;
            case DOOR_TARGET_BLOCK -> {
                String lower = raw.toLowerCase();
                if (!"all".equals(lower)) {
                    ResourceLocation id = ResourceLocation.tryParse(lower);
                    if (id == null || BuiltInRegistries.BLOCK.getOptional(id).isEmpty()) {
                        player.sendSystemMessage(TextFormatUtil.parse("&c[BossConfig] 不正なブロックIDです: " + raw + "（例: minecraft:black_wool または all）"));
                        BossConfigChestMenu.open(player);
                        return true;
                    }
                }
                preset.doorTargetBlock = lower;
            }
            case NEW_PRESET_NAME -> {
                if (!PRESET_ID_PATTERN.matcher(raw).matches()) {
                    player.sendSystemMessage(TextFormatUtil.parse("&c[BossConfig] プリセット名は半角英数字・_- (1〜24文字) で入力してください。"));
                    BossPresetSelectMenu.open(player);
                    return true;
                }
                if (!store.createBossPreset(raw, null)) {
                    player.sendSystemMessage(TextFormatUtil.parse("&c[BossConfig] すでに同名のプリセットが存在します: " + raw));
                } else {
                    player.sendSystemMessage(TextFormatUtil.parse("&a[BossConfig] 新規プリセット「&e" + raw.toLowerCase() + "&a」を作成し選択しました。"));
                }
                BossPresetSelectMenu.open(player);
                return true;
            }
            case COPY_PRESET_NAME -> {
                if (!PRESET_ID_PATTERN.matcher(raw).matches()) {
                    player.sendSystemMessage(TextFormatUtil.parse("&c[BossConfig] プリセット名は半角英数字・_- (1〜24文字) で入力してください。"));
                    BossPresetSelectMenu.open(player);
                    return true;
                }
                if (!store.createBossPreset(raw, preset.id)) {
                    player.sendSystemMessage(TextFormatUtil.parse("&c[BossConfig] すでに同名のプリセットが存在します: " + raw));
                } else {
                    player.sendSystemMessage(TextFormatUtil.parse("&a[BossConfig] 「&e" + preset.id + "&a」を「&e" + raw.toLowerCase() + "&a」へ複製しました。"));
                }
                BossPresetSelectMenu.open(player);
                return true;
            }
        }

        store.saveBossPreset(preset);
        BossEventManager.getInstance().syncBossBarForAll(player.getServer());
        player.sendSystemMessage(TextFormatUtil.parse("&a[BossConfig] &e" + p.field().label() + " &aを更新しました！"));
        BossConfigChestMenu.open(player);
        return true;
    }

    private static String getCurrentValue(StateStore.BossEventPreset p, InputField field) {
        return switch (field) {
            case WARNING_MESSAGE -> p.warningMessage;
            case TEASER_MESSAGE -> p.teaserMessage;
            case PRE_TP_REMINDER_MESSAGE -> p.preTpReminderMessage;
            case TEASER_DELAY_SECONDS -> String.valueOf(p.teaserDelaySeconds);
            case REWARD_WINNER_COUNT -> String.valueOf(p.rewardWinnerCount);
            case BOSS_NAME_TITLE -> p.bossNameTitle;
            case BOSS_SUBTITLE -> p.bossSubtitle;
            case PREPARING_STATUS -> p.preparingStatusName;
            case BATTLE_STATUS -> p.battleStatusName;
            case WAITING_BOSSBAR -> p.waitingBossBarText;
            case BATTLE_BOSSBAR -> p.battleBossBarText;
            case DOOR_TARGET_BLOCK -> p.doorTargetBlock;
            case LATE_JOIN_MESSAGE -> p.lateJoinSpectatorMessage;
            case NEW_PRESET_NAME, COPY_PRESET_NAME -> "";
        };
    }
}
