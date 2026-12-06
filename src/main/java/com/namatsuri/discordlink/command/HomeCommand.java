package com.namatsuri.discordlink.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.namatsuri.discordlink.config.StateStore;
import com.namatsuri.discordlink.home.HomeChestMenu;
import com.namatsuri.discordlink.home.HomeManager;
import com.namatsuri.discordlink.util.TextFormatUtil;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 共有拠点コマンド (/home, /home create, /home tp, /home delete, /home list)。
 */
public final class HomeCommand {
    private HomeCommand() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("home")
                .requires(source -> source.hasPermission(0))
                .executes(ctx -> {
                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                    HomeChestMenu.open(player, 0);
                    return 1;
                })
                .then(Commands.literal("create")
                        .then(Commands.argument("name", StringArgumentType.greedyString())
                                .executes(ctx -> {
                                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                                    String name = StringArgumentType.getString(ctx, "name");
                                    return HomeManager.getInstance().createHome(player, name) ? 1 : 0;
                                })))
                .then(Commands.literal("tp")
                        .then(Commands.argument("name", StringArgumentType.greedyString())
                                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(getAllHomeNames(), builder))
                                .executes(ctx -> {
                                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                                    String name = StringArgumentType.getString(ctx, "name");
                                    return HomeManager.getInstance().teleportToHome(player, name) ? 1 : 0;
                                })))
                .then(Commands.literal("delete")
                        .then(Commands.argument("name", StringArgumentType.greedyString())
                                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(getDeletableHomeNames(ctx.getSource()), builder))
                                .executes(ctx -> {
                                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                                    String name = StringArgumentType.getString(ctx, "name");
                                    return HomeManager.getInstance().deleteHome(player, name) ? 1 : 0;
                                })))
                .then(Commands.literal("list")
                        .executes(ctx -> {
                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                            sendHomeList(player);
                            return 1;
                        }))
                .then(Commands.literal("setmain")
                        .requires(source -> source.hasPermission(2))
                        .then(Commands.argument("name", StringArgumentType.greedyString())
                                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(getAllHomeNames(), builder))
                                .executes(ctx -> {
                                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                                    String name = StringArgumentType.getString(ctx, "name");
                                    return HomeManager.getInstance().setMainHome(player, name) ? 1 : 0;
                                })))
                .then(Commands.literal("clearmain")
                        .requires(source -> source.hasPermission(2))
                        .executes(ctx -> {
                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                            return HomeManager.getInstance().clearMainHome(player) ? 1 : 0;
                        })));
    }

    public static List<String> getAllHomeNames() {
        List<String> names = new ArrayList<>();
        for (StateStore.HomeEntry entry : StateStore.getInstance().getHomes().values()) {
            names.add(entry.name);
        }
        return names;
    }

    private static List<String> getDeletableHomeNames(CommandSourceStack source) {
        List<String> names = new ArrayList<>();
        boolean isOp = source.hasPermission(2);
        String uuid = source.getEntity() != null ? source.getEntity().getUUID().toString() : "";
        for (StateStore.HomeEntry entry : StateStore.getInstance().getHomes().values()) {
            if (isOp || uuid.equals(entry.ownerUuid)) {
                names.add(entry.name);
            }
        }
        return names;
    }

    private static void sendHomeList(ServerPlayer player) {
        Map<String, StateStore.HomeEntry> homes = StateStore.getInstance().getHomes();
        if (homes.isEmpty()) {
            player.sendSystemMessage(TextFormatUtil.parse("&6[Home] &7まだ登録された拠点はありません。&e/home create <名前> &7で登録できます。"));
            return;
        }
        player.sendSystemMessage(TextFormatUtil.parse("&6[Home] &f登録拠点一覧 (&e" + homes.size() + "件&f):"));
        for (StateStore.HomeEntry entry : homes.values()) {
            Component tpBtn = Component.literal(" [TP]")
                    .withStyle(style -> style
                            .withColor(ChatFormatting.GREEN)
                            .withBold(true)
                            .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/home tp " + entry.name))
                            .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal("クリックで「" + entry.name + "」へ移動"))));
            Component line = TextFormatUtil.parse(String.format(
                    "&7• &e%s &7(作成: &f%s&7, %s %.0f, %.0f, %.0f)",
                    entry.name, entry.ownerName, HomeManager.formatDimensionName(entry.dimension), entry.x, entry.y, entry.z
            )).append(tpBtn);
            player.sendSystemMessage(line);
        }
    }
}
