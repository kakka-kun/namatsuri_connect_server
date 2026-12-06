package com.namatsuri.discordlink.command;

import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.namatsuri.discordlink.config.StateStore;
import com.namatsuri.discordlink.home.HomeManager;
import com.namatsuri.discordlink.start.boss.BossConfigChestMenu;
import com.namatsuri.discordlink.start.boss.BossDoorWandHandler;
import com.namatsuri.discordlink.start.boss.BossDoorWandItem;
import com.namatsuri.discordlink.start.boss.BossEventManager;
import com.namatsuri.discordlink.start.boss.BossRewardEditMenu;
import com.namatsuri.discordlink.util.TextFormatUtil;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * /event boss-config サブコマンド群。
 */
public final class BossConfigCommand {
    private static final List<String> SET_KEYS = List.of(
            "teaserEnabled", "teaserDelaySeconds", "teaserMessage",
            "preTpReminderSeconds", "preTpReminderMessage", "showTeaserCountdown",
            "warningMessage", "bossNameTitle", "bossSubtitle",
            "titleFadeInTicks", "titleStayTicks", "titleFadeOutTicks",
            "preparingStatusName", "battleStatusName",
            "waitingBossBarText", "battleBossBarText",
            "bossBarColor", "bossBarOverlay",
            "darkenScreen", "showBossBarToRecordingMode",
            "darknessEffectEnabled", "darknessEffectTicks",
            "lateJoinSpectatorEnabled", "lateJoinSpectatorMessage",
            "setWorldAndPlayerRespawn", "doorExplosionFx", "doorLightningFx", "doorRestoreOnEnd",
            "rewardDistributionMode", "rewardWinnerCount", "suppressArenaMobDrops",
            "arenaTimeOfDay", "arenaWeather"
    );

    private BossConfigCommand() {
    }

    public static LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("boss-config")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    BossConfigChestMenu.open(ctx.getSource().getPlayerOrException());
                    return 1;
                })
                .then(Commands.literal("ui")
                        .executes(ctx -> {
                            BossConfigChestMenu.open(ctx.getSource().getPlayerOrException());
                            return 1;
                        }))
                .then(Commands.literal("menu")
                        .executes(ctx -> {
                            BossConfigChestMenu.open(ctx.getSource().getPlayerOrException());
                            return 1;
                        }))
                .then(Commands.literal("info")
                        .executes(ctx -> sendInfo(ctx.getSource())))
                .then(Commands.literal("wand")
                        .executes(ctx -> {
                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                            ItemStack wand = BossDoorWandItem.createWand();
                            if (!player.getInventory().add(wand)) {
                                player.drop(wand, false);
                            }
                            player.sendSystemMessage(TextFormatUtil.parse("&4[BossConfig] &aボス扉 範囲指定ワンド（ネザライトの剣）を付与しました。"));
                            BossDoorWandHandler.sendDoorSummary(player);
                            return 1;
                        }))
                .then(Commands.literal("tp")
                        .then(Commands.literal("here")
                                .executes(ctx -> {
                                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                                    StateStore store = StateStore.getInstance();
                                    StateStore.BossEventPreset p = store.getActiveBossPreset();
                                    p.arenaDimension = player.serverLevel().dimension().location().toString();
                                    p.arenaX = player.getX();
                                    p.arenaY = player.getY();
                                    p.arenaZ = player.getZ();
                                    p.arenaYaw = player.getYRot();
                                    p.arenaPitch = player.getXRot();
                                    store.saveBossPreset(p);
                                    ctx.getSource().sendSuccess(() -> TextFormatUtil.parse(String.format(
                                            "&4[BossConfig] &aTP場所を現在位置に設定しました [%s]: &b(%.1f, %.1f, %.1f)",
                                            p.id, p.arenaX, p.arenaY, p.arenaZ
                                    )), true);
                                    return 1;
                                }))
                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .executes(ctx -> setTpPos(ctx.getSource(), BlockPosArgument.getLoadedBlockPos(ctx, "pos"), 180.0f, 0.0f))
                                .then(Commands.argument("yaw", FloatArgumentType.floatArg(-180f, 360f))
                                        .executes(ctx -> setTpPos(ctx.getSource(), BlockPosArgument.getLoadedBlockPos(ctx, "pos"), FloatArgumentType.getFloat(ctx, "yaw"), 0.0f))
                                        .then(Commands.argument("pitch", FloatArgumentType.floatArg(-90f, 90f))
                                                .executes(ctx -> setTpPos(ctx.getSource(), BlockPosArgument.getLoadedBlockPos(ctx, "pos"), FloatArgumentType.getFloat(ctx, "yaw"), FloatArgumentType.getFloat(ctx, "pitch")))))))
                .then(Commands.literal("door")
                        .then(Commands.literal("pos1")
                                .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                        .executes(ctx -> setDoorPos(ctx.getSource(), BlockPosArgument.getLoadedBlockPos(ctx, "pos"), true))))
                        .then(Commands.literal("pos2")
                                .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                        .executes(ctx -> setDoorPos(ctx.getSource(), BlockPosArgument.getLoadedBlockPos(ctx, "pos"), false))))
                        .then(Commands.literal("clear")
                                .executes(ctx -> {
                                    StateStore store = StateStore.getInstance();
                                    StateStore.BossEventPreset p = store.getActiveBossPreset();
                                    p.doorHasPos1 = false;
                                    p.doorHasPos2 = false;
                                    store.saveBossPreset(p);
                                    ctx.getSource().sendSuccess(() -> TextFormatUtil.parse("&4[BossConfig] &7扉範囲をクリアしました。"), true);
                                    return 1;
                                }))
                        .then(Commands.literal("block")
                                .then(Commands.argument("blockId", StringArgumentType.word())
                                        .executes(ctx -> {
                                            String raw = StringArgumentType.getString(ctx, "blockId").trim().toLowerCase();
                                            if (!"all".equals(raw)) {
                                                ResourceLocation id = ResourceLocation.tryParse(raw);
                                                if (id == null || BuiltInRegistries.BLOCK.getOptional(id).isEmpty()) {
                                                    ctx.getSource().sendFailure(TextFormatUtil.parse("&c[BossConfig] 不正なブロックIDです: " + raw));
                                                    return 0;
                                                }
                                            }
                                            StateStore store = StateStore.getInstance();
                                            StateStore.BossEventPreset p = store.getActiveBossPreset();
                                            p.doorTargetBlock = raw;
                                            store.saveBossPreset(p);
                                            ctx.getSource().sendSuccess(() -> TextFormatUtil.parse("&4[BossConfig] &a破壊対象ブロックを &e" + raw + " &aに設定しました。"), true);
                                            return 1;
                                        })))
                        .then(Commands.literal("restore")
                                .then(Commands.argument("enabled", StringArgumentType.word())
                                        .suggests((ctx, b) -> SharedSuggestionProvider.suggest(List.of("true", "false"), b))
                                        .executes(ctx -> {
                                            boolean v = Boolean.parseBoolean(StringArgumentType.getString(ctx, "enabled"));
                                            StateStore store = StateStore.getInstance();
                                            StateStore.BossEventPreset p = store.getActiveBossPreset();
                                            p.doorRestoreOnEnd = v;
                                            store.saveBossPreset(p);
                                            ctx.getSource().sendSuccess(() -> TextFormatUtil.parse("&4[BossConfig] &a扉の終了時自動復元を " + (v ? "&aON" : "&cOFF") + " &aにしました。"), true);
                                            return 1;
                                        }))))
                .then(Commands.literal("reward")
                        .executes(ctx -> {
                            BossRewardEditMenu.open(ctx.getSource().getPlayerOrException());
                            return 1;
                        })
                        .then(Commands.literal("add-hand")
                                .executes(ctx -> {
                                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                                    ItemStack held = player.getMainHandItem();
                                    if (held.isEmpty()) {
                                        ctx.getSource().sendFailure(TextFormatUtil.parse("&c[BossConfig] メインハンドに報酬として登録したいアイテムを持ってください。"));
                                        return 0;
                                    }
                                    StateStore store = StateStore.getInstance();
                                    StateStore.BossEventPreset p = store.getActiveBossPreset();
                                    if (p.rewardItemSnbtList.size() >= BossRewardEditMenu.REWARD_SLOTS) {
                                        ctx.getSource().sendFailure(TextFormatUtil.parse("&c[BossConfig] 報酬スロット (最大27枠) がいっぱいです。"));
                                        return 0;
                                    }
                                    p.rewardItemSnbtList.addAll(BossRewardEditMenu.serializeItems(player.server.registryAccess(), List.of(held.copy())));
                                    store.saveBossPreset(p);
                                    ctx.getSource().sendSuccess(() -> TextFormatUtil.parse(
                                            "&4[BossConfig] &a手持ちアイテムを報酬リストに追加しました（計 " + p.rewardItemSnbtList.size() + " 枠）。"
                                    ), true);
                                    return 1;
                                }))
                        .then(Commands.literal("clear")
                                .executes(ctx -> {
                                    StateStore store = StateStore.getInstance();
                                    StateStore.BossEventPreset p = store.getActiveBossPreset();
                                    p.rewardItemSnbtList.clear();
                                    store.saveBossPreset(p);
                                    ctx.getSource().sendSuccess(() -> TextFormatUtil.parse("&4[BossConfig] &7登録報酬アイテムをすべてクリアしました。"), true);
                                    return 1;
                                })))
                .then(Commands.literal("set")
                        .then(Commands.argument("key", StringArgumentType.word())
                                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(SET_KEYS, builder))
                                .then(Commands.argument("value", StringArgumentType.greedyString())
                                        .executes(ctx -> setField(
                                                ctx.getSource(),
                                                StringArgumentType.getString(ctx, "key"),
                                                StringArgumentType.getString(ctx, "value")
                                        )))))
                .then(Commands.literal("preset")
                        .then(Commands.literal("list")
                                .executes(ctx -> {
                                    StateStore store = StateStore.getInstance();
                                    String active = store.getActiveBossPresetId();
                                    StringBuilder sb = new StringBuilder("&4[BossConfig] &fプリセット一覧: ");
                                    for (String id : store.getBossPresets().keySet()) {
                                        sb.append(id.equals(active) ? "&a[" + id + "] " : "&7" + id + " ");
                                    }
                                    ctx.getSource().sendSuccess(() -> TextFormatUtil.parse(sb.toString()), false);
                                    return 1;
                                }))
                        .then(Commands.literal("select")
                                .then(Commands.argument("id", StringArgumentType.word())
                                        .suggests((ctx, b) -> SharedSuggestionProvider.suggest(StateStore.getInstance().getBossPresets().keySet(), b))
                                        .executes(ctx -> {
                                            String id = StringArgumentType.getString(ctx, "id");
                                            if (!StateStore.getInstance().selectBossPreset(id)) {
                                                ctx.getSource().sendFailure(TextFormatUtil.parse("&c[BossConfig] プリセットが見つかりません: " + id));
                                                return 0;
                                            }
                                            BossEventManager.getInstance().syncBossBarForAll(ctx.getSource().getServer());
                                            ctx.getSource().sendSuccess(() -> TextFormatUtil.parse("&4[BossConfig] &aプリセット「&e" + id + "&a」を選択しました。"), true);
                                            return 1;
                                        })))
                        .then(Commands.literal("create")
                                .then(Commands.argument("id", StringArgumentType.word())
                                        .executes(ctx -> {
                                            String id = StringArgumentType.getString(ctx, "id");
                                            if (!StateStore.getInstance().createBossPreset(id, null)) {
                                                ctx.getSource().sendFailure(TextFormatUtil.parse("&c[BossConfig] 作成に失敗しました（重複または不正な名前）: " + id));
                                                return 0;
                                            }
                                            ctx.getSource().sendSuccess(() -> TextFormatUtil.parse("&4[BossConfig] &aプリセット「&e" + id + "&a」を作成しました。"), true);
                                            return 1;
                                        })))
                        .then(Commands.literal("copy")
                                .then(Commands.argument("newId", StringArgumentType.word())
                                        .executes(ctx -> {
                                            String newId = StringArgumentType.getString(ctx, "newId");
                                            StateStore store = StateStore.getInstance();
                                            if (!store.createBossPreset(newId, store.getActiveBossPresetId())) {
                                                ctx.getSource().sendFailure(TextFormatUtil.parse("&c[BossConfig] 複製に失敗しました: " + newId));
                                                return 0;
                                            }
                                            ctx.getSource().sendSuccess(() -> TextFormatUtil.parse("&4[BossConfig] &a現在のプリセットを「&e" + newId + "&a」へ複製しました。"), true);
                                            return 1;
                                        })))
                        .then(Commands.literal("delete")
                                .then(Commands.argument("id", StringArgumentType.word())
                                        .suggests((ctx, b) -> SharedSuggestionProvider.suggest(StateStore.getInstance().getBossPresets().keySet(), b))
                                        .executes(ctx -> {
                                            String id = StringArgumentType.getString(ctx, "id");
                                            if (!StateStore.getInstance().deleteBossPreset(id)) {
                                                ctx.getSource().sendFailure(TextFormatUtil.parse("&c[BossConfig] 削除できません（存在しないか最後の1件です）。"));
                                                return 0;
                                            }
                                            ctx.getSource().sendSuccess(() -> TextFormatUtil.parse("&4[BossConfig] &eプリセット「" + id + "」を削除しました。"), true);
                                            return 1;
                                        })))
                        .then(Commands.literal("reset")
                                .executes(ctx -> {
                                    StateStore store = StateStore.getInstance();
                                    StateStore.BossEventPreset p = store.resetBossPreset(store.getActiveBossPresetId());
                                    BossEventManager.getInstance().syncBossBarForAll(ctx.getSource().getServer());
                                    ctx.getSource().sendSuccess(() -> TextFormatUtil.parse("&4[BossConfig] &eプリセット「" + p.id + "」を初期値へリセットしました。"), true);
                                    return 1;
                                })));
    }

    private static int sendInfo(CommandSourceStack source) {
        StateStore.BossEventPreset p = StateStore.getInstance().getActiveBossPreset();
        source.sendSuccess(() -> TextFormatUtil.parse(String.format(
                "&4[BossConfig] &fプリセット: &e%s &7| &fTP: &b%s (%.1f, %.1f, %.1f) &7| &f扉対象: &e%s &7(復元:%s)",
                p.id, HomeManager.formatDimensionName(p.arenaDimension), p.arenaX, p.arenaY, p.arenaZ,
                p.doorTargetBlock, p.doorRestoreOnEnd ? "ON" : "OFF"
        )), false);
        source.sendSuccess(() -> TextFormatUtil.parse(String.format(
                "&7ボス名: &f%s &7| &7BossBar色/型: &e%s/%s",
                p.bossNameTitle, p.bossBarColor, p.bossBarOverlay
        )), false);
        return 1;
    }

    private static int setTpPos(CommandSourceStack source, BlockPos pos, float yaw, float pitch) {
        StateStore store = StateStore.getInstance();
        StateStore.BossEventPreset p = store.getActiveBossPreset();
        p.arenaDimension = source.getLevel().dimension().location().toString();
        p.arenaX = pos.getX() + 0.5;
        p.arenaY = pos.getY();
        p.arenaZ = pos.getZ() + 0.5;
        p.arenaYaw = yaw;
        p.arenaPitch = pitch;
        store.saveBossPreset(p);
        source.sendSuccess(() -> TextFormatUtil.parse(String.format(
                "&4[BossConfig] &aTP場所を設定しました [%s]: &b(%.1f, %.1f, %.1f)",
                p.id, p.arenaX, p.arenaY, p.arenaZ
        )), true);
        return 1;
    }

    private static int setDoorPos(CommandSourceStack source, BlockPos pos, boolean isPos1) {
        StateStore store = StateStore.getInstance();
        StateStore.BossEventPreset p = store.getActiveBossPreset();
        String dim = source.getLevel().dimension().location().toString();
        if (!dim.equals(p.doorDimension)) {
            if (isPos1) p.doorHasPos2 = false;
            else p.doorHasPos1 = false;
        }
        p.doorDimension = dim;
        if (isPos1) {
            p.doorHasPos1 = true;
            p.doorPos1X = pos.getX();
            p.doorPos1Y = pos.getY();
            p.doorPos1Z = pos.getZ();
        } else {
            p.doorHasPos2 = true;
            p.doorPos2X = pos.getX();
            p.doorPos2Y = pos.getY();
            p.doorPos2Z = pos.getZ();
        }
        store.saveBossPreset(p);
        source.sendSuccess(() -> TextFormatUtil.parse(String.format(
                "&4[BossConfig] &a扉 %s を設定しました: &b(%d, %d, %d)",
                isPos1 ? "Pos1" : "Pos2", pos.getX(), pos.getY(), pos.getZ()
        )), true);
        return 1;
    }

    private static int setField(CommandSourceStack source, String key, String value) {
        StateStore store = StateStore.getInstance();
        StateStore.BossEventPreset p = store.getActiveBossPreset();
        try {
            switch (key) {
                case "teaserEnabled" -> p.teaserEnabled = Boolean.parseBoolean(value.trim());
                case "teaserDelaySeconds" -> p.teaserDelaySeconds = Math.clamp(Integer.parseInt(value.trim()), 0, 7200);
                case "teaserMessage" -> p.teaserMessage = value;
                case "preTpReminderSeconds" -> p.preTpReminderSeconds = Math.clamp(Integer.parseInt(value.trim()), 0, 7200);
                case "preTpReminderMessage" -> p.preTpReminderMessage = value;
                case "showTeaserCountdown" -> p.showTeaserCountdown = Boolean.parseBoolean(value.trim());
                case "warningMessage" -> p.warningMessage = value;
                case "bossNameTitle" -> p.bossNameTitle = value;
                case "bossSubtitle" -> p.bossSubtitle = value;
                case "titleFadeInTicks" -> p.titleFadeInTicks = Math.max(0, Integer.parseInt(value.trim()));
                case "titleStayTicks" -> p.titleStayTicks = Math.max(10, Integer.parseInt(value.trim()));
                case "titleFadeOutTicks" -> p.titleFadeOutTicks = Math.max(0, Integer.parseInt(value.trim()));
                case "preparingStatusName" -> p.preparingStatusName = value;
                case "battleStatusName" -> p.battleStatusName = value;
                case "waitingBossBarText" -> p.waitingBossBarText = value;
                case "battleBossBarText" -> p.battleBossBarText = value;
                case "bossBarColor" -> p.bossBarColor = value.trim().toUpperCase();
                case "bossBarOverlay" -> p.bossBarOverlay = value.trim().toUpperCase();
                case "darkenScreen" -> p.darkenScreen = Boolean.parseBoolean(value.trim());
                case "showBossBarToRecordingMode" -> p.showBossBarToRecordingMode = Boolean.parseBoolean(value.trim());
                case "darknessEffectEnabled" -> p.darknessEffectEnabled = Boolean.parseBoolean(value.trim());
                case "darknessEffectTicks" -> p.darknessEffectTicks = Math.max(0, Integer.parseInt(value.trim()));
                case "lateJoinSpectatorEnabled" -> p.lateJoinSpectatorEnabled = Boolean.parseBoolean(value.trim());
                case "lateJoinSpectatorMessage" -> p.lateJoinSpectatorMessage = value;
                case "setWorldAndPlayerRespawn" -> p.setWorldAndPlayerRespawn = Boolean.parseBoolean(value.trim());
                case "doorExplosionFx" -> p.doorExplosionFx = Boolean.parseBoolean(value.trim());
                case "doorLightningFx" -> p.doorLightningFx = Boolean.parseBoolean(value.trim());
                case "doorRestoreOnEnd" -> p.doorRestoreOnEnd = Boolean.parseBoolean(value.trim());
                case "rewardDistributionMode" -> p.rewardDistributionMode = value.trim().toUpperCase();
                case "rewardWinnerCount" -> p.rewardWinnerCount = Math.clamp(Integer.parseInt(value.trim()), 1, 200);
                case "suppressArenaMobDrops" -> p.suppressArenaMobDrops = Boolean.parseBoolean(value.trim());
                case "arenaTimeOfDay" -> p.arenaTimeOfDay = Long.parseLong(value.trim());
                case "arenaWeather" -> p.arenaWeather = value.trim().toUpperCase();
                default -> {
                    source.sendFailure(TextFormatUtil.parse("&c[BossConfig] 不明なキーです: " + key));
                    return 0;
                }
            }
        } catch (NumberFormatException e) {
            source.sendFailure(TextFormatUtil.parse("&c[BossConfig] 数値の形式が不正です: " + value));
            return 0;
        }
        store.saveBossPreset(p);
        BossEventManager.getInstance().syncBossBarForAll(source.getServer());
        source.sendSuccess(() -> TextFormatUtil.parse("&4[BossConfig] &a" + key + " を更新しました。"), true);
        return 1;
    }
}
