package com.namatsuri.discordlink.start.ui;

import com.namatsuri.discordlink.analytics.AnalyticsWebServer;
import com.namatsuri.discordlink.bridge.DiscordBridgeManager;
import com.namatsuri.discordlink.config.DiscordLinkConfig;
import com.namatsuri.discordlink.start.EventStartManager;
import com.namatsuri.discordlink.tab.TabListManager;
import com.namatsuri.discordlink.util.TextFormatUtil;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.event.ServerChatEvent;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * /event menu 内の全設定GUIから namatsuri_discord-common.toml の数値・文字列項目をチャット入力で編集するマネージャー。
 */
public final class AdminConfigInputManager {
    private static final AdminConfigInputManager INSTANCE = new AdminConfigInputManager();
    private static final long TIMEOUT_MS = 120_000L;

    private record PendingEdit(
            String label,
            ModConfigSpec.ConfigValue<String> strTarget,
            ModConfigSpec.IntValue intTarget,
            int minInt,
            int maxInt,
            AdminSettingsChestMenu.Category returnCategory,
            long expiresAtMs
    ) {
    }

    private final Map<UUID, PendingEdit> pending = new ConcurrentHashMap<>();

    private AdminConfigInputManager() {
    }

    public static AdminConfigInputManager getInstance() {
        return INSTANCE;
    }

    public void beginStringEdit(
            ServerPlayer player,
            String label,
            ModConfigSpec.ConfigValue<String> target,
            AdminSettingsChestMenu.Category returnCategory
    ) {
        if (player == null || target == null) {
            return;
        }
        pending.put(player.getUUID(), new PendingEdit(
                label, target, null, 0, 0, returnCategory, System.currentTimeMillis() + TIMEOUT_MS
        ));
        prompt(player, label, target.get() == null ? "" : target.get());
    }

    public void beginIntEdit(
            ServerPlayer player,
            String label,
            ModConfigSpec.IntValue target,
            int min,
            int max,
            AdminSettingsChestMenu.Category returnCategory
    ) {
        if (player == null || target == null) {
            return;
        }
        pending.put(player.getUUID(), new PendingEdit(
                label + " (" + min + "〜" + max + ")", null, target, min, max, returnCategory, System.currentTimeMillis() + TIMEOUT_MS
        ));
        prompt(player, label + " (" + min + "〜" + max + ")", String.valueOf(target.get()));
    }

    private static void prompt(ServerPlayer player, String label, String current) {
        player.closeContainer();
        player.sendSystemMessage(TextFormatUtil.parse("&6[AdminConfig] &e" + label + " &fの新しい値をチャットに入力してください（2分以内）。"));
        Component copyBtn = Component.literal(" [現在値をコピー]")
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
        PendingEdit edit = pending.get(player.getUUID());
        if (edit == null) {
            return false;
        }
        if (System.currentTimeMillis() > edit.expiresAtMs()) {
            pending.remove(player.getUUID());
            return false;
        }

        event.setCanceled(true);
        pending.remove(player.getUUID());

        String raw = event.getRawText() == null ? "" : event.getRawText().trim();
        if ("cancel".equalsIgnoreCase(raw) || "キャンセル".equals(raw)) {
            player.sendSystemMessage(TextFormatUtil.parse("&7[AdminConfig] 入力をキャンセルしました。"));
            AdminSettingsChestMenu.open(player, edit.returnCategory());
            return true;
        }

        if (edit.intTarget() != null) {
            try {
                int parsed = Math.clamp(Integer.parseInt(raw), edit.minInt(), edit.maxInt());
                edit.intTarget().set(parsed);
            } catch (NumberFormatException e) {
                player.sendSystemMessage(TextFormatUtil.parse("&c[AdminConfig] 整数で入力してください: " + raw));
                AdminSettingsChestMenu.open(player, edit.returnCategory());
                return true;
            }
        } else if (edit.strTarget() != null) {
            edit.strTarget().set("none".equalsIgnoreCase(raw) ? "" : raw);
        }

        DiscordLinkConfig.saveConfig();
        DiscordBridgeManager.getInstance().onConfigReloaded();
        EventStartManager.getInstance().onConfigReloaded();
        TabListManager.getInstance().onConfigReloaded();
        AnalyticsWebServer.getInstance().restartIfNeeded();

        player.sendSystemMessage(TextFormatUtil.parse("&a[AdminConfig] &e" + edit.label() + " &aを保存し即時反映しました！"));
        AdminSettingsChestMenu.open(player, edit.returnCategory());
        return true;
    }
}
