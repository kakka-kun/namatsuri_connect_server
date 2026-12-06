package com.namatsuri.discordlink.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.namatsuri.discordlink.analytics.AnalyticsWebServer;
import com.namatsuri.discordlink.bridge.DiscordBridgeManager;
import com.namatsuri.discordlink.config.ConfigMigrationService;
import com.namatsuri.discordlink.start.EventStartManager;
import com.namatsuri.discordlink.tab.TabListManager;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

/**
 * サーバー管理者向けの /discordlink コマンド。
 */
public final class DiscordLinkCommand {
    private DiscordLinkCommand() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("discordlink")
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("status")
                        .executes(ctx -> {
                            DiscordBridgeManager manager = DiscordBridgeManager.getInstance();
                            manager.scheduleDebouncedStatusUpdate();
                            ctx.getSource().sendSuccess(
                                    () -> Component.literal("[DiscordLink] " + manager.getStatusSummary()),
                                    false
                            );
                            return 1;
                        }))
                .then(Commands.literal("chat")
                        .then(Commands.literal("enable")
                                .executes(ctx -> {
                                    DiscordBridgeManager.getInstance().setChatEnabled(true);
                                    ctx.getSource().sendSuccess(
                                            () -> Component.literal("[DiscordLink] 連携チャットを有効化しました。"),
                                            true
                                    );
                                    return 1;
                                }))
                        .then(Commands.literal("disable")
                                .executes(ctx -> {
                                    DiscordBridgeManager.getInstance().setChatEnabled(false);
                                    ctx.getSource().sendSuccess(
                                            () -> Component.literal("[DiscordLink] 連携チャットを無効化しました。"),
                                            true
                                    );
                                    return 1;
                                })))
                .then(Commands.literal("reload")
                        .executes(ctx -> {
                            DiscordBridgeManager.getInstance().onConfigReloaded();
                            EventStartManager.getInstance().onConfigReloaded();
                            TabListManager.getInstance().onConfigReloaded();
                            AnalyticsWebServer.getInstance().restartIfNeeded();
                            ctx.getSource().sendSuccess(
                                    () -> Component.literal("[DiscordLink] 設定を再適用しました。"),
                                    true
                            );
                            return 1;
                        }))
                .then(Commands.literal("teststartup")
                        .executes(ctx -> {
                            DiscordBridgeManager.getInstance().triggerStartupEmbedAsync();
                            ctx.getSource().sendSuccess(
                                    () -> Component.literal("[DiscordLink] 起動時カスタム Embed を送信しました。"),
                                    true
                            );
                            return 1;
                        }))
                .then(Commands.literal("migrate")
                        .executes(ctx -> {
                            ConfigMigrationService.MigrationReport report =
                                    ConfigMigrationService.getInstance().migrateFromPath(ctx.getSource().getServer(), "");
                            if (report.success()) {
                                ctx.getSource().sendSuccess(() -> Component.literal("[DiscordLink] " + report.summary()), true);
                                return 1;
                            } else {
                                ctx.getSource().sendFailure(Component.literal("[DiscordLink] " + report.summary()));
                                return 0;
                            }
                        })
                        .then(Commands.argument("path", StringArgumentType.greedyString())
                                .executes(ctx -> {
                                    String path = StringArgumentType.getString(ctx, "path");
                                    ConfigMigrationService.MigrationReport report =
                                            ConfigMigrationService.getInstance().migrateFromPath(ctx.getSource().getServer(), path);
                                    if (report.success()) {
                                        ctx.getSource().sendSuccess(() -> Component.literal("[DiscordLink] " + report.summary()), true);
                                        return 1;
                                    } else {
                                        ctx.getSource().sendFailure(Component.literal("[DiscordLink] " + report.summary()));
                                        return 0;
                                    }
                                }))));
    }
}
