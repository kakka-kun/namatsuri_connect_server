package com.namatsuri.discordlink.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.namatsuri.discordlink.sleep.SleepVoteManager;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.level.ServerPlayer;

/**
 * 夜スキップ投票用コマンド (/sleepvote および /event sleep-vote)。
 */
public final class SleepVoteCommand {
    private SleepVoteCommand() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(buildNode("sleepvote"));
    }

    public static LiteralArgumentBuilder<CommandSourceStack> buildNode(String literalName) {
        return Commands.literal(literalName)
                .requires(source -> source.hasPermission(0))
                .executes(ctx -> {
                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                    return SleepVoteManager.getInstance().startVoteByCommand(player) ? 1 : 0;
                })
                .then(Commands.literal("start")
                        .executes(ctx -> {
                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                            return SleepVoteManager.getInstance().startVoteByCommand(player) ? 1 : 0;
                        }))
                .then(Commands.literal("yes")
                        .executes(ctx -> {
                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                            return SleepVoteManager.getInstance().castVote(player, true) ? 1 : 0;
                        }))
                .then(Commands.literal("no")
                        .executes(ctx -> {
                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                            return SleepVoteManager.getInstance().castVote(player, false) ? 1 : 0;
                        }))
                .then(Commands.literal("cancel")
                        .requires(source -> source.hasPermission(2))
                        .executes(ctx -> SleepVoteManager.getInstance().cancelVoteByAdmin(ctx.getSource().getServer()) ? 1 : 0));
    }
}
