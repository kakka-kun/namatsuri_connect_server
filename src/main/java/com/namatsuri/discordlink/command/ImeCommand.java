package com.namatsuri.discordlink.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.namatsuri.discordlink.config.DiscordLinkConfig;
import com.namatsuri.discordlink.config.StateStore;
import com.namatsuri.discordlink.util.TextFormatUtil;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;

/**
 * ローマ字→ひらがな→漢字変換の個人設定コマンド (/ime)。
 */
public final class ImeCommand {
    private static final List<String> MODES = List.of("BOTH", "INLINE", "HOVER", "CONVERTED_ONLY");

    private ImeCommand() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("ime")
                .requires(source -> source.hasPermission(0))
                .executes(ctx -> showStatus(ctx.getSource().getPlayerOrException()))
                .then(Commands.literal("status")
                        .executes(ctx -> showStatus(ctx.getSource().getPlayerOrException())))
                .then(Commands.literal("on")
                        .executes(ctx -> setIme(ctx.getSource().getPlayerOrException(), true)))
                .then(Commands.literal("off")
                        .executes(ctx -> setIme(ctx.getSource().getPlayerOrException(), false)))
                .then(Commands.literal("toggle")
                        .executes(ctx -> {
                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                            boolean next = !StateStore.getInstance().isImeEnabledFor(player.getUUID());
                            return setIme(player, next);
                        }))
                .then(Commands.literal("kanji")
                        .then(Commands.literal("on")
                                .executes(ctx -> setKanji(ctx.getSource().getPlayerOrException(), true)))
                        .then(Commands.literal("off")
                                .executes(ctx -> setKanji(ctx.getSource().getPlayerOrException(), false)))
                        .then(Commands.literal("toggle")
                                .executes(ctx -> {
                                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                                    boolean next = !StateStore.getInstance().isImeKanjiEnabledFor(player.getUUID());
                                    return setKanji(player, next);
                                })))
                .then(Commands.literal("mode")
                        .requires(source -> source.hasPermission(2))
                        .then(Commands.argument("displayMode", StringArgumentType.word())
                                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(MODES, builder))
                                .executes(ctx -> {
                                    String mode = StringArgumentType.getString(ctx, "displayMode").trim().toUpperCase();
                                    if (!MODES.contains(mode)) {
                                        ctx.getSource().sendFailure(TextFormatUtil.parse("&c[IME] 指定可能なモード: BOTH, INLINE, HOVER, CONVERTED_ONLY"));
                                        return 0;
                                    }
                                    DiscordLinkConfig.INSTANCE.imeDisplayMode.set(mode);
                                    DiscordLinkConfig.SPEC.save();
                                    ctx.getSource().sendSuccess(() -> TextFormatUtil.parse("&6[IME] &a表示形式を &e" + mode + " &aに変更しました。"), true);
                                    return 1;
                                }))));
    }

    private static int showStatus(ServerPlayer player) {
        StateStore store = StateStore.getInstance();
        DiscordLinkConfig cfg = DiscordLinkConfig.INSTANCE;
        boolean globalIme = cfg.imeEnabled.get();
        boolean selfIme = store.isImeEnabledFor(player.getUUID());
        boolean selfKanji = store.isImeKanjiEnabledFor(player.getUUID());
        player.sendSystemMessage(TextFormatUtil.parse(String.format(
                "&6[IME] &fローマ字変換: %s &7| &f漢字変換: %s &7| &f表示形式: &e%s &7| &fスキップ記号: &b%s",
                (globalIme && selfIme) ? "&aON" : "&cOFF",
                selfKanji ? "&aON" : "&cOFF",
                cfg.imeDisplayMode.get(),
                cfg.imeBypassPrefix.get()
        )));
        return 1;
    }

    private static int setIme(ServerPlayer player, boolean enabled) {
        StateStore.getInstance().setImeEnabledFor(player.getUUID(), enabled);
        player.sendSystemMessage(TextFormatUtil.parse("&6[IME] &fローマ字変換を " + (enabled ? "&aON" : "&cOFF") + " &fにしました。"));
        return 1;
    }

    private static int setKanji(ServerPlayer player, boolean enabled) {
        StateStore.getInstance().setImeKanjiEnabledFor(player.getUUID(), enabled);
        player.sendSystemMessage(TextFormatUtil.parse("&6[IME] &fGoogle IME 漢字変換を " + (enabled ? "&aON" : "&cOFF") + " &fにしました。"));
        return 1;
    }
}
