package com.namatsuri.discordlink.sleep;

import com.namatsuri.discordlink.config.DiscordLinkConfig;
import com.namatsuri.discordlink.start.boss.BossEventManager;
import com.namatsuri.discordlink.util.TextFormatUtil;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * ベッド就寝人数が不足していてもクリック投票で夜（・雷雨）をスキップできるマネージャー。
 */
public final class SleepVoteManager {
    private static final SleepVoteManager INSTANCE = new SleepVoteManager();

    private final Map<UUID, Boolean> votes = new ConcurrentHashMap<>();
    private boolean voteActive = false;
    private long voteEndsAtMs = 0L;
    private long cooldownUntilMs = 0L;
    private int tickCounter = 0;

    private SleepVoteManager() {
    }

    public static SleepVoteManager getInstance() {
        return INSTANCE;
    }

    public void onServerStarted() {
        resetState();
    }

    public void onServerStopping() {
        resetState();
    }

    private void resetState() {
        votes.clear();
        voteActive = false;
        voteEndsAtMs = 0L;
        cooldownUntilMs = 0L;
        tickCounter = 0;
    }

    public void onServerTick(MinecraftServer server) {
        if (server == null || !DiscordLinkConfig.SPEC.isLoaded() || !DiscordLinkConfig.INSTANCE.sleepVoteEnabled.get()) {
            return;
        }
        tickCounter++;
        if (tickCounter < 20) {
            return;
        }
        tickCounter = 0;

        if (BossEventManager.getInstance().isBossEventActive()) {
            if (voteActive) {
                votes.clear();
                voteActive = false;
            }
            return;
        }

        ServerLevel overworld = server.getLevel(Level.OVERWORLD);
        if (overworld == null) {
            return;
        }

        if (voteActive) {
            if (!isSkippableNightOrThunder(overworld)) {
                votes.clear();
                voteActive = false;
                return;
            }
            syncSleepingPlayersAsYes(overworld);
            if (tryInstantPass(server, overworld)) {
                return;
            }
            if (System.currentTimeMillis() >= voteEndsAtMs) {
                finishVoteByTimer(server, overworld);
            }
            return;
        }

        // 投票未開始時: オーバーワールドで誰かがベッドに入っており、かつバニラ標準だけでは即スキップできない場合に自動開始
        if (System.currentTimeMillis() < cooldownUntilMs || !isSkippableNightOrThunder(overworld)) {
            return;
        }

        ServerPlayer firstSleeper = null;
        int sleepingCount = 0;
        int nonSpectatorCount = 0;
        for (ServerPlayer p : overworld.players()) {
            if (!p.isSpectator()) {
                nonSpectatorCount++;
                if (p.isSleeping()) {
                    sleepingCount++;
                    if (firstSleeper == null && p.getSleepTimer() >= 15) {
                        firstSleeper = p;
                    }
                }
            }
        }

        if (firstSleeper == null || nonSpectatorCount <= 0) {
            return;
        }

        int vanillaPct = Math.clamp(overworld.getGameRules().getInt(GameRules.RULE_PLAYERS_SLEEPING_PERCENTAGE), 0, 100);
        int neededVanilla = Math.max(1, (int) Math.ceil((nonSpectatorCount * vanillaPct) / 100.0));
        if (sleepingCount >= neededVanilla) {
            // バニラ標準の就寝人数を満たしているため投票不要
            return;
        }

        startVote(server, overworld, firstSleeper, true);
    }

    public boolean startVoteByCommand(ServerPlayer player) {
        if (player == null || player.getServer() == null) {
            return false;
        }
        if (!DiscordLinkConfig.INSTANCE.sleepVoteEnabled.get()) {
            player.sendSystemMessage(TextFormatUtil.parse("&c[夜投票] 現在、夜スキップ投票機能は無効化されています。"));
            return false;
        }
        if (BossEventManager.getInstance().isBossEventActive()) {
            player.sendSystemMessage(TextFormatUtil.parse("&c[夜投票] ボスイベント中は夜スキップ投票を使用できません。"));
            return false;
        }
        MinecraftServer server = player.getServer();
        ServerLevel overworld = server.getLevel(Level.OVERWORLD);
        if (overworld == null || !isSkippableNightOrThunder(overworld)) {
            player.sendSystemMessage(TextFormatUtil.parse("&e[夜投票] 現在は夜（または雷雨）ではないため投票を開始できません。"));
            return false;
        }
        if (voteActive) {
            sendVoteStatusAndButtons(player, overworld);
            return true;
        }
        long remainCd = (cooldownUntilMs - System.currentTimeMillis() + 999L) / 1000L;
        if (remainCd > 0) {
            player.sendSystemMessage(TextFormatUtil.parse("&c[夜投票] 直前の投票が否決されたためクールダウン中です（あと &e" + remainCd + "秒&c）。"));
            return false;
        }
        return startVote(server, overworld, player, false);
    }

    private boolean startVote(MinecraftServer server, ServerLevel overworld, ServerPlayer initiator, boolean triggeredByBed) {
        votes.clear();
        voteActive = true;
        int durationSec = DiscordLinkConfig.INSTANCE.sleepVoteDurationSeconds.get();
        voteEndsAtMs = System.currentTimeMillis() + durationSec * 1000L;

        votes.put(initiator.getUUID(), true);
        syncSleepingPlayersAsYes(overworld);

        String reason = triggeredByBed
                ? "&e" + initiator.getName().getString() + " &fさんがベッドに入りました！"
                : "&e" + initiator.getName().getString() + " &fさんが夜スキップ投票を開始しました！";

        Component header = TextFormatUtil.parse(String.format(
                "&6&l[夜スキップ投票] &r%s &7(%d秒後に集計 — 賛成多数で朝になります)",
                reason, durationSec
        ));
        Component buttons = buildVoteButtonsComponent(overworld);

        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            p.sendSystemMessage(header);
            p.sendSystemMessage(buttons);
            p.playNotifySound(SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.MASTER, 0.75f, 1.2f);
        }

        tryInstantPass(server, overworld);
        return true;
    }

    public boolean castVote(ServerPlayer player, boolean approve) {
        if (player == null || player.getServer() == null) {
            return false;
        }
        MinecraftServer server = player.getServer();
        ServerLevel overworld = server.getLevel(Level.OVERWORLD);
        if (!voteActive || overworld == null || !isSkippableNightOrThunder(overworld)) {
            if (approve && overworld != null && isSkippableNightOrThunder(overworld)) {
                return startVoteByCommand(player);
            }
            player.sendSystemMessage(TextFormatUtil.parse("&c[夜投票] 現在進行中の夜スキップ投票はありません。"));
            return false;
        }

        if (!approve && player.isSleeping()) {
            player.sendSystemMessage(TextFormatUtil.parse("&e[夜投票] ベッドで就寝中は自動的に「賛成」扱いになります（反対する場合はベッドから起きてください）。"));
            return false;
        }

        Boolean prev = votes.put(player.getUUID(), approve);
        syncSleepingPlayersAsYes(overworld);
        VoteTally tally = computeTally(overworld);

        player.playNotifySound(SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.MASTER, 0.7f, approve ? 1.2f : 0.85f);
        if (prev == null || prev != approve) {
            String choiceLabel = approve ? "&a賛成" : "&c反対";
            Component updateMsg = TextFormatUtil.parse(String.format(
                    "&6[夜投票] &e%s &fさんが %s &fに投票しました &7(現在: &a賛成 %d &7/ &c反対 %d&7)",
                    player.getName().getString(), choiceLabel, tally.yesCount(), tally.noCount()
            ));
            server.getPlayerList().broadcastSystemMessage(updateMsg, false);
        } else {
            player.sendSystemMessage(TextFormatUtil.parse(String.format(
                    "&6[夜投票] &fすでに%sに投票済みです &7(現在: &a賛成 %d &7/ &c反対 %d&7)",
                    approve ? "&a賛成" : "&c反対", tally.yesCount(), tally.noCount()
            )));
        }

        tryInstantPass(server, overworld);
        return true;
    }

    public boolean cancelVoteByAdmin(MinecraftServer server) {
        if (!voteActive) {
            return false;
        }
        votes.clear();
        voteActive = false;
        if (server != null) {
            server.getPlayerList().broadcastSystemMessage(
                    TextFormatUtil.parse("&6[夜投票] &e管理者により夜スキップ投票がキャンセルされました。"),
                    false
            );
        }
        return true;
    }

    private void sendVoteStatusAndButtons(ServerPlayer player, ServerLevel overworld) {
        VoteTally tally = computeTally(overworld);
        long remainSec = Math.max(1L, (voteEndsAtMs - System.currentTimeMillis() + 999L) / 1000L);
        player.sendSystemMessage(TextFormatUtil.parse(String.format(
                "&6[夜投票] &f現在投票受付中です（残り &e%d秒 &f— &a賛成 %d &7/ &c反対 %d&f）",
                remainSec, tally.yesCount(), tally.noCount()
        )));
        player.sendSystemMessage(buildVoteButtonsComponent(overworld));
    }

    private Component buildVoteButtonsComponent(ServerLevel overworld) {
        VoteTally tally = computeTally(overworld);
        MutableComponent yesBtn = Component.literal(" [☀ 賛成（朝にする）] ")
                .withStyle(s -> s
                        .withColor(ChatFormatting.GREEN)
                        .withBold(true)
                        .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/sleepvote yes"))
                        .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal("クリックして朝へのスキップに賛成する"))));
        MutableComponent noBtn = Component.literal(" [🌙 反対（夜のまま）] ")
                .withStyle(s -> s
                        .withColor(ChatFormatting.RED)
                        .withBold(true)
                        .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/sleepvote no"))
                        .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal("クリックして夜のまま維持する"))));
        MutableComponent status = TextFormatUtil.parse(String.format(
                " &7(現在: &a%d &7/ &c%d&7)", tally.yesCount(), tally.noCount()
        ));
        return Component.empty().append(yesBtn).append(noBtn).append(status);
    }

    private void syncSleepingPlayersAsYes(ServerLevel overworld) {
        for (ServerPlayer p : overworld.players()) {
            if (p.isSleeping()) {
                votes.put(p.getUUID(), true);
            }
        }
    }

    private boolean tryInstantPass(MinecraftServer server, ServerLevel overworld) {
        VoteTally tally = computeTally(overworld);
        if (tally.eligibleTotal() <= 0) {
            return false;
        }
        int pct = DiscordLinkConfig.INSTANCE.sleepVoteInstantPassPercentage.get();
        boolean reached = pct >= 100
                ? tally.yesCount() >= tally.eligibleTotal()
                : (tally.yesCount() * 100 > tally.eligibleTotal() * pct);
        if (reached && tally.yesCount() > tally.noCount()) {
            skipToMorning(server, overworld, tally, true);
            return true;
        }
        return false;
    }

    private void finishVoteByTimer(MinecraftServer server, ServerLevel overworld) {
        syncSleepingPlayersAsYes(overworld);
        VoteTally tally = computeTally(overworld);
        if (tally.yesCount() > tally.noCount()) {
            skipToMorning(server, overworld, tally, false);
        } else {
            votes.clear();
            voteActive = false;
            int cdSec = DiscordLinkConfig.INSTANCE.sleepVoteCooldownSeconds.get();
            cooldownUntilMs = System.currentTimeMillis() + cdSec * 1000L;
            server.getPlayerList().broadcastSystemMessage(TextFormatUtil.parse(String.format(
                    "&6[夜投票] &e投票終了 — 賛成 %d / 反対 %d のため、このまま夜を継続します。",
                    tally.yesCount(), tally.noCount()
            )), false);
        }
    }

    private void skipToMorning(MinecraftServer server, ServerLevel overworld, VoteTally tally, boolean instant) {
        List<UUID> restedPlayers = new ArrayList<>();
        for (Map.Entry<UUID, Boolean> e : votes.entrySet()) {
            if (Boolean.TRUE.equals(e.getValue())) {
                restedPlayers.add(e.getKey());
            }
        }

        votes.clear();
        voteActive = false;
        cooldownUntilMs = 0L;

        if (overworld.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT)) {
            long current = overworld.getDayTime();
            long rem = current % 24000L;
            long add = 24000L - rem;
            if (add > 0L && add < 24000L) {
                overworld.setDayTime(current + add);
            }
        }

        for (ServerPlayer sleeper : List.copyOf(overworld.players())) {
            if (sleeper.isSleeping()) {
                sleeper.stopSleepInBed(false, false);
            }
        }

        if (overworld.getGameRules().getBoolean(GameRules.RULE_WEATHER_CYCLE)
                && (overworld.isRaining() || overworld.isThundering())) {
            overworld.resetWeatherCycle();
        }

        // 就寝または賛成投票したプレイヤーの不眠統計（ファントム湧きタイマー）をリセット
        for (UUID u : restedPlayers) {
            ServerPlayer p = server.getPlayerList().getPlayer(u);
            if (p != null) {
                p.resetStat(Stats.CUSTOM.get(Stats.TIME_SINCE_REST));
            }
        }

        String prefix = instant ? "賛成が規定数に達したため" : "投票可決により";
        Component morningMsg = TextFormatUtil.parse(String.format(
                "&6&l[夜スキップ投票] &a☀ %s朝になりました！おはようございます！ &7(賛成 %d / 反対 %d)",
                prefix, tally.yesCount(), tally.noCount()
        ));
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            p.sendSystemMessage(morningMsg);
            p.playNotifySound(SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.MASTER, 0.7f, 1.2f);
        }
    }

    private VoteTally computeTally(ServerLevel overworld) {
        int yes = 0;
        int no = 0;
        MinecraftServer server = overworld.getServer();
        for (Map.Entry<UUID, Boolean> entry : votes.entrySet()) {
            ServerPlayer p = server.getPlayerList().getPlayer(entry.getKey());
            if (p == null) {
                continue;
            }
            if (Boolean.TRUE.equals(entry.getValue()) || p.isSleeping()) {
                yes++;
            } else {
                no++;
            }
        }

        boolean excludeOps = DiscordLinkConfig.INSTANCE.sleepVoteExcludeOpsFromTotal.get();
        int eligible = 0;
        int fallbackAllSurvival = 0;
        for (ServerPlayer p : overworld.players()) {
            if (!p.isAlive()) {
                continue;
            }
            GameType gm = p.gameMode.getGameModeForPlayer();
            if (gm == GameType.CREATIVE || gm == GameType.SPECTATOR) {
                continue;
            }
            fallbackAllSurvival++;
            if (excludeOps && p.hasPermissions(2)) {
                continue;
            }
            eligible++;
        }
        if (eligible == 0) {
            eligible = fallbackAllSurvival;
        }
        return new VoteTally(yes, no, eligible);
    }

    public static boolean isSkippableNightOrThunder(ServerLevel overworld) {
        if (overworld == null) {
            return false;
        }
        if (overworld.isThundering()) {
            return true;
        }
        long timeOfDay = overworld.getDayTime() % 24000L;
        return timeOfDay >= 12541L && timeOfDay <= 23458L;
    }

    private record VoteTally(int yesCount, int noCount, int eligibleTotal) {
    }
}
