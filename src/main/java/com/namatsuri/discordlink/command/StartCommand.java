package com.namatsuri.discordlink.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.namatsuri.discordlink.analytics.AnalyticsCollector;
import com.namatsuri.discordlink.analytics.AnalyticsWebServer;
import com.namatsuri.discordlink.bridge.DiscordBridgeManager;
import com.namatsuri.discordlink.chest.PrivateChestManager;
import com.namatsuri.discordlink.config.ConfigMigrationService;
import com.namatsuri.discordlink.config.StateStore;
import com.namatsuri.discordlink.gameplay.SitManager;
import com.namatsuri.discordlink.home.HomeManager;
import com.namatsuri.discordlink.network.ServerVisualBridge;
import com.namatsuri.discordlink.spawn.SpawnLocationManager;
import com.namatsuri.discordlink.start.CheckpointManager;
import com.namatsuri.discordlink.start.EventStartManager;
import com.namatsuri.discordlink.start.PlayerJoinTracker;
import com.namatsuri.discordlink.start.PlayerModeManager;
import com.namatsuri.discordlink.start.boss.BossEventManager;
import com.namatsuri.discordlink.start.boss.BossRewardClaimMenu;
import com.namatsuri.discordlink.start.boss.BossRewardEditMenu;
import com.namatsuri.discordlink.start.ui.RecordingModeSelectMenu;
import com.namatsuri.discordlink.start.wand.TpWandHandler;
import com.namatsuri.discordlink.start.wand.TpWandItem;
import com.namatsuri.discordlink.tab.TabListManager;
import com.namatsuri.discordlink.util.TextFormatUtil;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.Collection;
import java.util.List;
import java.util.Set;

/**
 * マイクラ交流会用の /event コマンド (/event start, /event menu 等)。
 */
public final class StartCommand {
    private StartCommand() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("event")
                .then(Commands.literal("start")
                        .requires(source -> source.hasPermission(2))
                        .executes(ctx -> {
                            MinecraftServer server = ctx.getSource().getServer();
                            Collection<ServerPlayer> players = server.getPlayerList().getPlayers();
                            return EventStartManager.getInstance().executeStart(server, players, ctx.getSource()) ? 1 : 0;
                        })
                        .then(Commands.argument("targets", EntityArgument.players())
                                .executes(ctx -> {
                                    MinecraftServer server = ctx.getSource().getServer();
                                    Collection<ServerPlayer> targets = EntityArgument.getPlayers(ctx, "targets");
                                    return EventStartManager.getInstance().executeStart(server, targets, ctx.getSource()) ? 1 : 0;
                                })))
                .then(Commands.literal("stop")
                        .requires(source -> source.hasPermission(2))
                        .executes(ctx -> {
                            EventStartManager.getInstance().stopEvent(ctx.getSource().getServer());
                            ctx.getSource().sendSuccess(
                                    () -> TextFormatUtil.parse("&6[Event] &eゲームを終了し、イベントHUDを停止しました。"),
                                    true
                            );
                            return 1;
                        }))
                .then(Commands.literal("status")
                        .requires(source -> source.hasPermission(2))
                        .executes(ctx -> {
                            EventStartManager mgr = EventStartManager.getInstance();
                            ctx.getSource().sendSuccess(
                                    () -> TextFormatUtil.parse(String.format(
                                            "&6[Event] &fゲーム状態: %s &7(進行中判定: %s)",
                                            mgr.getStatusDisplayName(),
                                            mgr.isGameInProgress() ? "&aはい" : "&7いいえ"
                                    )),
                                    false
                            );
                            return 1;
                        }))
                .then(Commands.literal("resume")
                        .requires(source -> source.hasPermission(2))
                        .executes(ctx -> EventStartManager.getInstance().resumeEvent(ctx.getSource().getServer(), ctx.getSource()) ? 1 : 0))
                .then(Commands.literal("pause")
                        .requires(source -> source.hasPermission(2))
                        .executes(ctx -> EventStartManager.getInstance().pauseEvent(ctx.getSource().getServer(), ctx.getSource()) ? 1 : 0))
                .then(Commands.literal("hud")
                        .requires(source -> source.hasPermission(2))
                        .then(Commands.literal("show")
                                .executes(ctx -> EventStartManager.getInstance().setGlobalHudVisible(ctx.getSource().getServer(), true, ctx.getSource()) ? 1 : 0))
                        .then(Commands.literal("hide")
                                .executes(ctx -> EventStartManager.getInstance().setGlobalHudVisible(ctx.getSource().getServer(), false, ctx.getSource()) ? 1 : 0))
                        .then(Commands.literal("toggle")
                                .executes(ctx -> EventStartManager.getInstance().toggleGlobalHud(ctx.getSource().getServer(), ctx.getSource()) ? 1 : 0)))
                .then(Commands.literal("wand")
                        .requires(source -> source.hasPermission(2))
                        .executes(ctx -> {
                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                            ItemStack wand = TpWandItem.createWand();
                            if (!player.getInventory().add(wand)) {
                                player.drop(wand, false);
                            }
                            player.sendSystemMessage(TextFormatUtil.parse("&6[Event] &aTP範囲指定用の専用金の斧を付与しました。左クリックでPos1、右クリックでPos2を指定してください。"));
                            return 1;
                        }))
                .then(Commands.literal("pos")
                        .requires(source -> source.hasPermission(2))
                        .executes(ctx -> {
                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                            TpWandHandler.sendAreaSummary(player);
                            return 1;
                        }))
                .then(Commands.literal("pos1")
                        .requires(source -> source.hasPermission(2))
                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .executes(ctx -> {
                                    BlockPos pos = BlockPosArgument.getLoadedBlockPos(ctx, "pos");
                                    String dim = ctx.getSource().getLevel().dimension().location().toString();
                                    StateStore.getInstance().setTpPos1(dim, pos);
                                    ctx.getSource().sendSuccess(
                                            () -> TextFormatUtil.parse(String.format("&6[Event] &ePos1 &fを設定しました: &b(%d, %d, %d) &7[%s]", pos.getX(), pos.getY(), pos.getZ(), dim)),
                                            true
                                    );
                                    return 1;
                                })))
                .then(Commands.literal("pos2")
                        .requires(source -> source.hasPermission(2))
                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .executes(ctx -> {
                                    BlockPos pos = BlockPosArgument.getLoadedBlockPos(ctx, "pos");
                                    String dim = ctx.getSource().getLevel().dimension().location().toString();
                                    StateStore.getInstance().setTpPos2(dim, pos);
                                    ctx.getSource().sendSuccess(
                                            () -> TextFormatUtil.parse(String.format("&6[Event] &bPos2 &fを設定しました: &b(%d, %d, %d) &7[%s]", pos.getX(), pos.getY(), pos.getZ(), dim)),
                                            true
                                    );
                                    return 1;
                                })))
                .then(Commands.literal("clear")
                        .requires(source -> source.hasPermission(2))
                        .executes(ctx -> {
                            StateStore.getInstance().clearTpArea();
                            ctx.getSource().sendSuccess(
                                    () -> TextFormatUtil.parse("&6[Event] &7TP範囲 (Pos1 / Pos2) をクリアしました。"),
                                    true
                            );
                            return 1;
                        }))
                .then(Commands.literal("menu")
                        .requires(source -> source.hasPermission(2))
                        .executes(ctx -> {
                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                            EventStartManager.getInstance().openMenu(player);
                            return 1;
                        }))
                .then(Commands.literal("mode")
                        .requires(source -> source.hasPermission(0))
                        .executes(ctx -> {
                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                            RecordingModeSelectMenu.open(player);
                            return 1;
                        })
                        .then(Commands.literal("status")
                                .executes(ctx -> {
                                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                                    boolean recording = PlayerModeManager.getInstance().isRecordingMode(player);
                                    player.sendSystemMessage(TextFormatUtil.parse(
                                            "&6[Event] &f現在の参加モード: "
                                                    + (recording ? "&b撮影モード（スコアボード・ボスバー非表示）" : "&a参加者モード（スコアボード・ボスバー表示）")
                                                    + " &7(/event mode で切替)"
                                    ));
                                    return 1;
                                }))
                        .then(Commands.literal("recording")
                                .executes(ctx -> {
                                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                                    PlayerModeManager.getInstance().setMode(player, PlayerModeManager.PlayerMode.RECORDING);
                                    player.sendSystemMessage(TextFormatUtil.parse("&b[Event] 撮影モード &fに切り替えました（スコアボード・ボスバー非表示）。"));
                                    return 1;
                                }))
                        .then(Commands.literal("participant")
                                .executes(ctx -> {
                                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                                    PlayerModeManager.getInstance().setMode(player, PlayerModeManager.PlayerMode.PARTICIPANT);
                                    player.sendSystemMessage(TextFormatUtil.parse("&a[Event] 参加者モード &fに切り替えました（スコアボード・ボスバー表示）。"));
                                    return 1;
                                })))
                .then(Commands.literal("visualtest")
                        .requires(source -> source.hasPermission(2))
                        .then(Commands.argument("type", StringArgumentType.word())
                                .executes(ctx -> {
                                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                                    String type = StringArgumentType.getString(ctx, "type").toLowerCase();
                                    boolean hasClient = ServerVisualBridge.hasVisualClient(player);
                                    switch (type) {
                                        case "start" -> ServerVisualBridge.triggerStartEvent(player);
                                        case "welcome" -> ServerVisualBridge.triggerWelcome(player, false);
                                        case "first_welcome" -> ServerVisualBridge.triggerWelcome(player, true);
                                        case "tp" -> ServerVisualBridge.triggerTeleportFlash(player);
                                        case "stop" -> ServerVisualBridge.triggerStopEvent(player);
                                        default -> {
                                            ctx.getSource().sendFailure(TextFormatUtil.parse("&c[Event] 指定可能な種別: start, welcome, first_welcome, tp, stop"));
                                            return 0;
                                        }
                                    }
                                    ctx.getSource().sendSuccess(
                                            () -> TextFormatUtil.parse(String.format(
                                                    "&6[Event] &fビジュアル演出テスト (&e%s&f) を送信しました。クライアントMOD状態: %s",
                                                    type, hasClient ? "&a接続済み" : "&c未導入(送信スキップ)"
                                            )),
                                            false
                                    );
                                    return 1;
                                })))
                .then(Commands.literal("analytics")
                        .requires(source -> source.hasPermission(2))
                        .executes(ctx -> {
                            AnalyticsWebServer web = AnalyticsWebServer.getInstance();
                            AnalyticsCollector collector = AnalyticsCollector.getInstance();
                            String status = web.isRunning()
                                    ? "&a稼働中 &7(" + web.getUrl() + ")"
                                    : "&c停止中";
                            ctx.getSource().sendSuccess(
                                    () -> TextFormatUtil.parse(String.format(
                                            "&6[Event] &fWebアナリティクス: %s &7| &f平均TPS: &b%.2f &7| &f記録プレイヤー数: &e%d人",
                                            status, collector.getSessionAverageTps(), collector.getTrackedPlayerCount()
                                    )),
                                    false
                            );
                            return 1;
                        }))
                .then(Commands.literal("day-count")
                        .requires(source -> source.hasPermission(2))
                        .then(Commands.argument("day", IntegerArgumentType.integer(1, 3))
                                .executes(ctx -> {
                                    int day = IntegerArgumentType.getInteger(ctx, "day");
                                    EventStartManager.getInstance().setDayCount(ctx.getSource().getServer(), day, ctx.getSource());
                                    return 1;
                                })))
                .then(Commands.literal("rtp")
                        .requires(source -> source.hasPermission(2))
                        .then(Commands.literal("all")
                                .executes(ctx -> EventStartManager.getInstance().executeArbitraryRandomTp(
                                        ctx.getSource().getServer(),
                                        EventStartManager.RtpTargetFilter.ALL,
                                        null, null, ctx.getSource()
                                ) ? 1 : 0))
                        .then(Commands.literal("new")
                                .executes(ctx -> EventStartManager.getInstance().executeArbitraryRandomTp(
                                        ctx.getSource().getServer(),
                                        EventStartManager.RtpTargetFilter.NEW_TODAY,
                                        null, null, ctx.getSource()
                                ) ? 1 : 0))
                        .then(Commands.literal("existing")
                                .executes(ctx -> EventStartManager.getInstance().executeArbitraryRandomTp(
                                        ctx.getSource().getServer(),
                                        EventStartManager.RtpTargetFilter.EXISTING,
                                        null, null, ctx.getSource()
                                ) ? 1 : 0))
                        .then(Commands.literal("unstarted")
                                .executes(ctx -> EventStartManager.getInstance().executeArbitraryRandomTp(
                                        ctx.getSource().getServer(),
                                        EventStartManager.RtpTargetFilter.UNSTARTED,
                                        null, null, ctx.getSource()
                                ) ? 1 : 0))
                        .then(Commands.literal("date")
                                .then(Commands.argument("date", StringArgumentType.word())
                                        .suggests((ctx, b) -> SharedSuggestionProvider.suggest(List.of("today", PlayerJoinTracker.getTodayLogicalDate()), b))
                                        .executes(ctx -> executeRtpByDate(ctx.getSource(), StringArgumentType.getString(ctx, "date"), "first_join"))
                                        .then(Commands.argument("mode", StringArgumentType.word())
                                                .suggests((ctx, b) -> SharedSuggestionProvider.suggest(List.of("first_join", "joined"), b))
                                                .executes(ctx -> executeRtpByDate(
                                                        ctx.getSource(),
                                                        StringArgumentType.getString(ctx, "date"),
                                                        StringArgumentType.getString(ctx, "mode")
                                                )))))
                        .then(Commands.literal("targets")
                                .then(Commands.argument("players", EntityArgument.players())
                                        .executes(ctx -> EventStartManager.getInstance().executeArbitraryRandomTp(
                                                ctx.getSource().getServer(),
                                                EventStartManager.RtpTargetFilter.EXPLICIT_TARGETS,
                                                null,
                                                EntityArgument.getPlayers(ctx, "players"),
                                                ctx.getSource()
                                        ) ? 1 : 0))))
                .then(Commands.literal("tp-exclude")
                        .requires(source -> source.hasPermission(2))
                        .then(Commands.literal("list")
                                .executes(ctx -> {
                                    Set<String> entries = StateStore.getInstance().getTpExcludedEntries();
                                    String joined = entries.isEmpty() ? "(個別登録なし — OP・クリエイティブ・スペクテイターは自動除外)" : String.join(", ", entries);
                                    ctx.getSource().sendSuccess(() -> TextFormatUtil.parse("&6[Event] &fランダムTP個別除外リスト: &e" + joined), false);
                                    return 1;
                                }))
                        .then(Commands.literal("add")
                                .then(Commands.argument("playerOrUuid", StringArgumentType.word())
                                        .suggests((ctx, b) -> SharedSuggestionProvider.suggest(ctx.getSource().getOnlinePlayerNames(), b))
                                        .executes(ctx -> {
                                            String raw = StringArgumentType.getString(ctx, "playerOrUuid");
                                            if (!StateStore.getInstance().addTpExcludedEntry(raw)) {
                                                ctx.getSource().sendFailure(TextFormatUtil.parse("&e[Event] すでに除外リストに登録されています: " + raw));
                                                return 0;
                                            }
                                            ctx.getSource().sendSuccess(() -> TextFormatUtil.parse("&6[Event] &a「&e" + raw + "&a」をランダムTP除外リストに追加しました。"), true);
                                            return 1;
                                        })))
                        .then(Commands.literal("remove")
                                .then(Commands.argument("playerOrUuid", StringArgumentType.word())
                                        .suggests((ctx, b) -> SharedSuggestionProvider.suggest(StateStore.getInstance().getTpExcludedEntries(), b))
                                        .executes(ctx -> {
                                            String raw = StringArgumentType.getString(ctx, "playerOrUuid");
                                            if (!StateStore.getInstance().removeTpExcludedEntry(raw)) {
                                                ctx.getSource().sendFailure(TextFormatUtil.parse("&c[Event] 除外リストに見つかりません: " + raw));
                                                return 0;
                                            }
                                            ctx.getSource().sendSuccess(() -> TextFormatUtil.parse("&6[Event] &e「" + raw + "」をランダムTP除外リストから解除しました。"), true);
                                            return 1;
                                        }))))
                .then(Commands.literal("boss-event")
                        .requires(source -> source.hasPermission(2))
                        .executes(ctx -> BossEventManager.getInstance().prepareBossEvent(ctx.getSource().getServer(), ctx.getSource()) ? 1 : 0)
                        .then(Commands.literal("now")
                                .executes(ctx -> BossEventManager.getInstance().prepareBossEventImmediate(ctx.getSource().getServer(), ctx.getSource()) ? 1 : 0))
                        .then(Commands.literal("cancel")
                                .executes(ctx -> BossEventManager.getInstance().cancelBossTeaser(ctx.getSource().getServer(), ctx.getSource()) ? 1 : 0))
                        .then(Commands.argument("delaySeconds", IntegerArgumentType.integer(0, 7200))
                                .executes(ctx -> BossEventManager.getInstance().triggerBossEvent(
                                        ctx.getSource().getServer(),
                                        ctx.getSource(),
                                        IntegerArgumentType.getInteger(ctx, "delaySeconds")
                                ) ? 1 : 0)))
                .then(Commands.literal("boss-reward")
                        .requires(source -> source.hasPermission(2))
                        .then(Commands.literal("give")
                                .executes(ctx -> BossEventManager.getInstance().distributeBossRewards(
                                        ctx.getSource().getServer(), null, null, ctx.getSource()
                                ) ? 1 : 0)
                                .then(Commands.argument("presetId", StringArgumentType.word())
                                        .suggests((ctx, b) -> SharedSuggestionProvider.suggest(StateStore.getInstance().getBossPresets().keySet(), b))
                                        .executes(ctx -> BossEventManager.getInstance().distributeBossRewards(
                                                ctx.getSource().getServer(),
                                                StringArgumentType.getString(ctx, "presetId"),
                                                null,
                                                ctx.getSource()
                                        ) ? 1 : 0)))
                        .then(Commands.literal("give-targets")
                                .then(Commands.argument("targets", EntityArgument.players())
                                        .executes(ctx -> BossEventManager.getInstance().distributeBossRewards(
                                                ctx.getSource().getServer(),
                                                null,
                                                EntityArgument.getPlayers(ctx, "targets"),
                                                ctx.getSource()
                                        ) ? 1 : 0)))
                        .then(Commands.literal("edit")
                                .executes(ctx -> {
                                    BossRewardEditMenu.open(ctx.getSource().getPlayerOrException());
                                    return 1;
                                })))
                .then(Commands.literal("reward")
                        .requires(source -> source.hasPermission(0))
                        .executes(ctx -> BossRewardClaimMenu.open(ctx.getSource().getPlayerOrException()) ? 1 : 0))
                .then(Commands.literal("spawn")
                        .requires(source -> source.hasPermission(2))
                        .executes(ctx -> SpawnLocationManager.getInstance().sendInfo(ctx.getSource()))
                        .then(Commands.literal("info")
                                .executes(ctx -> SpawnLocationManager.getInstance().sendInfo(ctx.getSource())))
                        .then(Commands.literal("initial")
                                .then(Commands.literal("here")
                                        .executes(ctx -> SpawnLocationManager.getInstance().setInitialHere(ctx.getSource().getPlayerOrException())))
                                .then(Commands.literal("clear")
                                        .executes(ctx -> SpawnLocationManager.getInstance().clearInitial(ctx.getSource())))
                                .then(Commands.literal("set")
                                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                                .executes(ctx -> SpawnLocationManager.getInstance().setInitialPos(ctx.getSource(), BlockPosArgument.getLoadedBlockPos(ctx, "pos"), 0.0f, 0.0f))
                                                .then(Commands.argument("yaw", FloatArgumentType.floatArg(-180f, 360f))
                                                        .executes(ctx -> SpawnLocationManager.getInstance().setInitialPos(ctx.getSource(), BlockPosArgument.getLoadedBlockPos(ctx, "pos"), FloatArgumentType.getFloat(ctx, "yaw"), 0.0f))
                                                        .then(Commands.argument("pitch", FloatArgumentType.floatArg(-90f, 90f))
                                                                .executes(ctx -> SpawnLocationManager.getInstance().setInitialPos(ctx.getSource(), BlockPosArgument.getLoadedBlockPos(ctx, "pos"), FloatArgumentType.getFloat(ctx, "yaw"), FloatArgumentType.getFloat(ctx, "pitch"))))))))
                        .then(Commands.literal("respawn")
                                .then(Commands.literal("here")
                                        .executes(ctx -> SpawnLocationManager.getInstance().setRespawnHere(ctx.getSource().getPlayerOrException())))
                                .then(Commands.literal("clear")
                                        .executes(ctx -> SpawnLocationManager.getInstance().clearRespawn(ctx.getSource())))
                                .then(Commands.literal("set")
                                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                                .executes(ctx -> SpawnLocationManager.getInstance().setRespawnPos(ctx.getSource(), BlockPosArgument.getLoadedBlockPos(ctx, "pos"), 0.0f, 0.0f))
                                                .then(Commands.argument("yaw", FloatArgumentType.floatArg(-180f, 360f))
                                                        .executes(ctx -> SpawnLocationManager.getInstance().setRespawnPos(ctx.getSource(), BlockPosArgument.getLoadedBlockPos(ctx, "pos"), FloatArgumentType.getFloat(ctx, "yaw"), 0.0f))
                                                        .then(Commands.argument("pitch", FloatArgumentType.floatArg(-90f, 90f))
                                                                .executes(ctx -> SpawnLocationManager.getInstance().setRespawnPos(ctx.getSource(), BlockPosArgument.getLoadedBlockPos(ctx, "pos"), FloatArgumentType.getFloat(ctx, "yaw"), FloatArgumentType.getFloat(ctx, "pitch")))))))))
                .then(Commands.literal("cp")
                        .requires(source -> source.hasPermission(0))
                        .executes(ctx -> CheckpointManager.getInstance().teleportToLastCheckpoint(ctx.getSource().getPlayerOrException()) ? 1 : 0))
                .then(Commands.literal("checkpoint")
                        .requires(source -> source.hasPermission(2))
                        .then(Commands.literal("set")
                                .then(Commands.argument("name", StringArgumentType.word())
                                        .executes(ctx -> CheckpointManager.getInstance().setCheckpointHere(
                                                ctx.getSource().getPlayerOrException(),
                                                StringArgumentType.getString(ctx, "name")
                                        ) ? 1 : 0)))
                        .then(Commands.literal("remove")
                                .then(Commands.argument("name", StringArgumentType.word())
                                        .suggests((ctx, b) -> SharedSuggestionProvider.suggest(CheckpointManager.getInstance().getCheckpointKeys(), b))
                                        .executes(ctx -> CheckpointManager.getInstance().removeCheckpoint(
                                                ctx.getSource(),
                                                StringArgumentType.getString(ctx, "name")
                                        ) ? 1 : 0)))
                        .then(Commands.literal("list")
                                .executes(ctx -> CheckpointManager.getInstance().sendList(ctx.getSource())))
                        .then(Commands.literal("clear")
                                .executes(ctx -> {
                                    CheckpointManager.getInstance().clearAll(ctx.getSource());
                                    return 1;
                                })))
                .then(Commands.literal("pchest")
                        .requires(source -> source.hasPermission(0))
                        .executes(ctx -> {
                            PrivateChestManager.sendStatus(ctx.getSource().getPlayerOrException());
                            return 1;
                        })
                        .then(Commands.literal("status")
                                .executes(ctx -> {
                                    PrivateChestManager.sendStatus(ctx.getSource().getPlayerOrException());
                                    return 1;
                                }))
                        .then(Commands.literal("craft")
                                .executes(ctx -> PrivateChestManager.craftFromVanillaChest(ctx.getSource().getPlayerOrException()) ? 1 : 0))
                        .then(Commands.literal("give")
                                .requires(source -> source.hasPermission(2))
                                .then(Commands.argument("target", EntityArgument.player())
                                        .executes(ctx -> {
                                            PrivateChestManager.giveByAdmin(ctx.getSource(), EntityArgument.getPlayer(ctx, "target"), 1);
                                            return 1;
                                        })
                                        .then(Commands.argument("count", IntegerArgumentType.integer(1, 64))
                                                .executes(ctx -> {
                                                    PrivateChestManager.giveByAdmin(
                                                            ctx.getSource(),
                                                            EntityArgument.getPlayer(ctx, "target"),
                                                            IntegerArgumentType.getInteger(ctx, "count")
                                                    );
                                                    return 1;
                                                }))))
                        .then(Commands.literal("admin-remove")
                                .requires(source -> source.hasPermission(2))
                                .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                        .executes(ctx -> PrivateChestManager.adminRemoveAt(
                                                ctx.getSource(),
                                                BlockPosArgument.getLoadedBlockPos(ctx, "pos")
                                        ) ? 1 : 0))))
                .then(Commands.literal("sit")
                        .requires(source -> source.hasPermission(0))
                        .executes(ctx -> {
                            SitManager.toggleForPlayer(ctx.getSource().getPlayerOrException());
                            return 1;
                        })
                        .then(Commands.literal("on")
                                .executes(ctx -> {
                                    SitManager.setForPlayer(ctx.getSource().getPlayerOrException(), true);
                                    return 1;
                                }))
                        .then(Commands.literal("off")
                                .executes(ctx -> {
                                    SitManager.setForPlayer(ctx.getSource().getPlayerOrException(), false);
                                    return 1;
                                }))
                        .then(Commands.literal("toggle")
                                .executes(ctx -> {
                                    SitManager.toggleForPlayer(ctx.getSource().getPlayerOrException());
                                    return 1;
                                })))
                .then(SleepVoteCommand.buildNode("sleep-vote"))
                .then(Commands.literal("boss-event-start")
                        .requires(source -> source.hasPermission(2))
                        .executes(ctx -> BossEventManager.getInstance().startBossBattle(ctx.getSource().getServer(), ctx.getSource()) ? 1 : 0))
                .then(Commands.literal("boss-event-end")
                        .requires(source -> source.hasPermission(2))
                        .executes(ctx -> BossEventManager.getInstance().endBossEvent(ctx.getSource().getServer(), ctx.getSource()) ? 1 : 0))
                .then(Commands.literal("boss-leave")
                        .requires(source -> source.hasPermission(0))
                        .executes(ctx -> {
                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                            return BossEventManager.getInstance().leaveSpectatingAndStart(player) ? 1 : 0;
                        }))
                .then(Commands.literal("start-select")
                        .requires(source -> source.hasPermission(0))
                        .executes(ctx -> {
                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                            return EventStartManager.getInstance().openFirstJoinSpawnSelectIfPending(player) ? 1 : 0;
                        }))
                .then(Commands.literal("main-home")
                        .requires(source -> source.hasPermission(2))
                        .then(Commands.literal("here")
                                .executes(ctx -> {
                                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                                    return HomeManager.getInstance().setMainHomeHere(player) ? 1 : 0;
                                }))
                        .then(Commands.literal("set")
                                .then(Commands.argument("name", StringArgumentType.greedyString())
                                        .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(HomeCommand.getAllHomeNames(), builder))
                                        .executes(ctx -> {
                                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                                            String name = StringArgumentType.getString(ctx, "name");
                                            return HomeManager.getInstance().setMainHome(player, name) ? 1 : 0;
                                        })))
                        .then(Commands.literal("clear")
                                .executes(ctx -> {
                                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                                    return HomeManager.getInstance().clearMainHome(player) ? 1 : 0;
                                })))
                .then(BossConfigCommand.build())
                .then(Commands.literal("migrate-config")
                        .requires(source -> source.hasPermission(2))
                        .executes(ctx -> {
                            ConfigMigrationService.MigrationReport report =
                                    ConfigMigrationService.getInstance().migrateFromPath(ctx.getSource().getServer(), "");
                            if (report.success()) {
                                ctx.getSource().sendSuccess(() -> TextFormatUtil.parse("&6[Event] &a" + report.summary()), true);
                                return 1;
                            } else {
                                ctx.getSource().sendFailure(TextFormatUtil.parse("&c[Event] " + report.summary()));
                                return 0;
                            }
                        })
                        .then(Commands.argument("path", StringArgumentType.greedyString())
                                .executes(ctx -> {
                                    String path = StringArgumentType.getString(ctx, "path");
                                    ConfigMigrationService.MigrationReport report =
                                            ConfigMigrationService.getInstance().migrateFromPath(ctx.getSource().getServer(), path);
                                    if (report.success()) {
                                        ctx.getSource().sendSuccess(() -> TextFormatUtil.parse("&6[Event] &a" + report.summary()), true);
                                        return 1;
                                    } else {
                                        ctx.getSource().sendFailure(TextFormatUtil.parse("&c[Event] " + report.summary()));
                                        return 0;
                                    }
                                })))
                .then(Commands.literal("reload")
                        .requires(source -> source.hasPermission(2))
                        .executes(ctx -> {
                            DiscordBridgeManager.getInstance().onConfigReloaded();
                            EventStartManager.getInstance().onConfigReloaded();
                            TabListManager.getInstance().onConfigReloaded();
                            AnalyticsWebServer.getInstance().restartIfNeeded();
                            ctx.getSource().sendSuccess(
                                    () -> TextFormatUtil.parse("&6[Event] &a全設定を再適用しました。"),
                                    true
                            );
                            return 1;
                        })));
    }

    private static int executeRtpByDate(CommandSourceStack source, String rawDate, String rawMode) {
        String date = PlayerJoinTracker.parseDateArgument(rawDate);
        if (date == null) {
            source.sendFailure(TextFormatUtil.parse("&c[Event] 日付は YYYY-MM-DD 形式（例: 2026-12-03）または today で指定してください。"));
            return 0;
        }
        EventStartManager.RtpTargetFilter filter;
        if ("first_join".equalsIgnoreCase(rawMode) || "first".equalsIgnoreCase(rawMode)) {
            filter = EventStartManager.RtpTargetFilter.DATE_FIRST_JOIN;
        } else if ("joined".equalsIgnoreCase(rawMode) || "join".equalsIgnoreCase(rawMode)) {
            filter = EventStartManager.RtpTargetFilter.DATE_JOINED;
        } else {
            source.sendFailure(TextFormatUtil.parse("&c[Event] 判定種別は first_join（その日が初参加）または joined（その日に参加）を指定してください。"));
            return 0;
        }
        return EventStartManager.getInstance().executeArbitraryRandomTp(
                source.getServer(), filter, date, null, source
        ) ? 1 : 0;
    }
}
