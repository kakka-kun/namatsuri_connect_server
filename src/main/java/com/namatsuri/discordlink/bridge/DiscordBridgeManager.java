package com.namatsuri.discordlink.bridge;

import com.namatsuri.discordlink.config.DiscordLinkConfig;
import com.namatsuri.discordlink.config.StateStore;
import com.namatsuri.discordlink.discord.DiscordEmbed;
import com.namatsuri.discordlink.discord.DiscordGatewayClient;
import com.namatsuri.discordlink.discord.DiscordIncomingMessage;
import com.namatsuri.discordlink.discord.DiscordRestClient;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * Minecraft サーバーと Discord 間の連携全体を制御するマネージャー。
 */
public final class DiscordBridgeManager {
    private static final Logger LOGGER = LoggerFactory.getLogger(DiscordBridgeManager.class);
    private static final DiscordBridgeManager INSTANCE = new DiscordBridgeManager();
    private static final Pattern COLOR_CODE_PATTERN = Pattern.compile("&([0-9a-fk-orA-FK-OR])");

    private final StateStore stateStore = StateStore.getInstance();
    private final DiscordRestClient restClient = new DiscordRestClient(10);
    private final DiscordGatewayClient gatewayClient = new DiscordGatewayClient(restClient, this::onDiscordMessage);

    private volatile MinecraftServer server;
    private ScheduledExecutorService executor;
    private ScheduledFuture<?> periodicStatusTask;
    private ScheduledFuture<?> debouncedStatusTask;

    private DiscordBridgeManager() {
    }

    public static DiscordBridgeManager getInstance() {
        return INSTANCE;
    }

    public synchronized void onServerStarted(MinecraftServer server) {
        this.server = server;
        this.stateStore.load();
        ensureExecutor();

        DiscordLinkConfig cfg = DiscordLinkConfig.INSTANCE;
        restClient.setTimeoutSeconds(cfg.requestTimeoutSeconds.get());

        String token = cfg.getBotToken();
        if (token.isEmpty()) {
            LOGGER.info("Discord Bot Token が未設定です。config/namatsuri_discord-common.toml を設定してください。");
            return;
        }

        reconcileGateway();

        if (cfg.startupEnabled.get()) {
            executor.execute(this::sendStartupEmbed);
        }

        if (cfg.statusEnabled.get()) {
            executor.execute(this::refreshOnlineStatusEmbedNow);
            schedulePeriodicStatusTask();
        }
    }

    public synchronized void onServerStopping(MinecraftServer server) {
        cancelStatusTasks();
        gatewayClient.stop();

        DiscordLinkConfig cfg = DiscordLinkConfig.INSTANCE;
        String token = cfg.getBotToken();
        String statusChannelId = cfg.resolveStatusChannelId();
        if (cfg.statusEnabled.get() && !token.isEmpty() && !statusChannelId.isEmpty() && executor != null && !executor.isShutdown()) {
            int maxPlayers = server != null ? server.getMaxPlayers() : 0;
            try {
                Future<?> future = executor.submit(() -> updateStatusEmbed(false, 0, maxPlayers, List.of()));
                long waitSeconds = Math.min(8L, Math.max(2L, cfg.requestTimeoutSeconds.get()));
                future.get(waitSeconds, TimeUnit.SECONDS);
            } catch (Exception e) {
                LOGGER.warn("Failed to update offline status embed on shutdown: {}", e.getMessage());
            }
        }

        if (executor != null) {
            executor.shutdownNow();
            executor = null;
        }
        this.server = null;
    }

    public synchronized void onConfigReloaded() {
        DiscordLinkConfig cfg = DiscordLinkConfig.INSTANCE;
        restClient.setTimeoutSeconds(cfg.requestTimeoutSeconds.get());
        if (server == null) {
            return;
        }
        reconcileGateway();
        cancelStatusTasks();
        if (cfg.statusEnabled.get() && !cfg.getBotToken().isEmpty()) {
            schedulePeriodicStatusTask();
            scheduleDebouncedStatusUpdate();
        }
    }

    public synchronized void setChatEnabled(boolean enabled) {
        DiscordLinkConfig.INSTANCE.chatEnabled.set(enabled);
        DiscordLinkConfig.SPEC.save();
        if (server != null) {
            reconcileGateway();
        }
    }

    public void onMinecraftChat(ServerPlayer player, String rawMessage) {
        DiscordLinkConfig cfg = DiscordLinkConfig.INSTANCE;
        if (!cfg.chatEnabled.get() || !cfg.mcToDiscord.get()) {
            return;
        }
        if (rawMessage == null || rawMessage.isBlank()) {
            return;
        }
        String token = cfg.getBotToken();
        String channelId = cfg.resolveChatChannelId();
        if (token.isEmpty() || channelId.isEmpty()) {
            return;
        }

        String formatted = cfg.mcToDiscordFormat.get()
                .replace("{player}", player.getName().getString())
                .replace("{message}", rawMessage);

        boolean allowMentions = cfg.allowMentions.get();
        submitAsync(() -> restClient.sendMessage(token, channelId, formatted, null, allowMentions));
    }

    public void onPlayerJoin(ServerPlayer player) {
        scheduleDebouncedStatusUpdate();
        sendJoinLeaveMessage(player, true);
    }

    public void onPlayerLeave(ServerPlayer player) {
        scheduleDebouncedStatusUpdate();
        sendJoinLeaveMessage(player, false);
    }

    private void sendJoinLeaveMessage(ServerPlayer player, boolean join) {
        DiscordLinkConfig cfg = DiscordLinkConfig.INSTANCE;
        if (!cfg.chatEnabled.get() || !cfg.mcToDiscord.get() || !cfg.sendJoinLeaveMessages.get()) {
            return;
        }
        String token = cfg.getBotToken();
        String channelId = cfg.resolveChatChannelId();
        if (token.isEmpty() || channelId.isEmpty()) {
            return;
        }

        String playerName = player.getName().getString();
        String uuid = player.getUUID().toString();
        String uuidNoDash = uuid.replace("-", "");
        MinecraftServer srv = this.server;
        int onlineCount = 0;
        if (srv != null) {
            for (ServerPlayer onlinePlayer : srv.getPlayerList().getPlayers()) {
                if (join || !onlinePlayer.getUUID().equals(player.getUUID())) {
                    onlineCount++;
                }
            }
        }
        int maxPlayers = srv != null ? srv.getMaxPlayers() : 0;

        String skinHeadUrl = cfg.skinHeadUrlTemplate.get()
                .replace("{uuid}", uuid)
                .replace("{uuid_nodash}", uuidNoDash)
                .replace("{player}", playerName);

        String template = join ? cfg.joinMessageFormat.get() : cfg.leaveMessageFormat.get();
        String description = template
                .replace("{player}", playerName)
                .replace("{online}", String.valueOf(onlineCount))
                .replace("{max}", String.valueOf(maxPlayers));

        int color = DiscordLinkConfig.parseHexColor(
                join ? cfg.joinEmbedColor.get() : cfg.leaveEmbedColor.get(),
                join ? 0x57F287 : 0xED4245
        );

        DiscordEmbed embed = DiscordEmbed.builder()
                .author(playerName, skinHeadUrl)
                .title(join ? cfg.joinEmbedTitle.get() : cfg.leaveEmbedTitle.get())
                .description(description)
                .thumbnailUrl(skinHeadUrl)
                .color(color)
                .footer(cfg.statusServerName.get() + " | オンライン: " + onlineCount + " / " + maxPlayers, "")
                .timestamp(Instant.now())
                .build();

        submitAsync(() -> restClient.sendMessage(token, channelId, "", embed, false));
    }

    public void scheduleDebouncedStatusUpdate() {
        DiscordLinkConfig cfg = DiscordLinkConfig.INSTANCE;
        if (server == null || !cfg.statusEnabled.get() || cfg.getBotToken().isEmpty()) {
            return;
        }
        synchronized (this) {
            ensureExecutor();
            if (debouncedStatusTask != null) {
                debouncedStatusTask.cancel(false);
            }
            debouncedStatusTask = executor.schedule(this::dispatchStatusSnapshotFromServerThread, 1, TimeUnit.SECONDS);
        }
    }

    public void triggerStartupEmbedAsync() {
        if (server == null) {
            return;
        }
        submitAsync(this::sendStartupEmbed);
    }

    public String getStatusSummary() {
        DiscordLinkConfig cfg = DiscordLinkConfig.INSTANCE;
        boolean hasToken = !cfg.getBotToken().isEmpty();
        boolean chatOn = cfg.chatEnabled.get();
        boolean gatewayOn = gatewayClient.isConnected();
        boolean statusOn = cfg.statusEnabled.get();
        boolean startupOn = cfg.startupEnabled.get();
        return String.format(
                "Token:%s | 連携チャット:%s (Gateway:%s) | ステータスEmbed:%s | 起動Embed:%s",
                hasToken ? "設定済" : "未設定",
                chatOn ? "有効" : "無効",
                gatewayOn ? "接続中" : "停止中",
                statusOn ? "有効" : "無効",
                startupOn ? "有効" : "無効"
        );
    }

    private void reconcileGateway() {
        DiscordLinkConfig cfg = DiscordLinkConfig.INSTANCE;
        String token = cfg.getBotToken();
        if (!token.isEmpty() && cfg.chatEnabled.get() && cfg.discordToMc.get()) {
            gatewayClient.start(token);
        } else {
            gatewayClient.stop();
        }
    }

    private synchronized void schedulePeriodicStatusTask() {
        ensureExecutor();
        if (periodicStatusTask != null) {
            periodicStatusTask.cancel(false);
        }
        int interval = Math.max(10, DiscordLinkConfig.INSTANCE.statusUpdateIntervalSeconds.get());
        periodicStatusTask = executor.scheduleAtFixedRate(
                this::dispatchStatusSnapshotFromServerThread,
                interval,
                interval,
                TimeUnit.SECONDS
        );
    }

    private synchronized void cancelStatusTasks() {
        if (periodicStatusTask != null) {
            periodicStatusTask.cancel(false);
            periodicStatusTask = null;
        }
        if (debouncedStatusTask != null) {
            debouncedStatusTask.cancel(false);
            debouncedStatusTask = null;
        }
    }

    private void dispatchStatusSnapshotFromServerThread() {
        MinecraftServer srv = this.server;
        if (srv == null) {
            return;
        }
        srv.execute(this::refreshOnlineStatusEmbedNow);
    }

    private void refreshOnlineStatusEmbedNow() {
        MinecraftServer srv = this.server;
        if (srv == null) {
            return;
        }
        List<String> playerNames = srv.getPlayerList().getPlayers().stream()
                .map(p -> p.getName().getString())
                .sorted(String::compareToIgnoreCase)
                .toList();
        int onlineCount = playerNames.size();
        int maxPlayers = srv.getMaxPlayers();
        submitAsync(() -> updateStatusEmbed(true, onlineCount, maxPlayers, playerNames));
    }

    private void updateStatusEmbed(boolean online, int playerCount, int maxPlayers, List<String> playerNames) {
        DiscordLinkConfig cfg = DiscordLinkConfig.INSTANCE;
        String token = cfg.getBotToken();
        String channelId = cfg.resolveStatusChannelId();
        if (token.isEmpty() || channelId.isEmpty()) {
            return;
        }

        String serverName = cfg.statusServerName.get();
        String title = (online ? cfg.statusOnlineTitle.get() : cfg.statusOfflineTitle.get())
                .replace("{server_name}", serverName);
        String description = (online ? cfg.statusOnlineDescription.get() : cfg.statusOfflineDescription.get())
                .replace("{server_name}", serverName);
        int color = DiscordLinkConfig.parseHexColor(
                online ? cfg.statusOnlineColor.get() : cfg.statusOfflineColor.get(),
                online ? 0x57F287 : 0xED4245
        );

        DiscordEmbed.Builder builder = DiscordEmbed.builder()
                .title(title)
                .description(description)
                .color(color)
                .addField(
                        cfg.statusFieldLabel.get(),
                        online ? cfg.statusOnlineValue.get() : cfg.statusOfflineValue.get(),
                        true
                )
                .addField(
                        cfg.statusPlayersFieldLabel.get(),
                        cfg.statusPlayersValueFormat.get()
                                .replace("{online}", String.valueOf(playerCount))
                                .replace("{max}", String.valueOf(maxPlayers)),
                        true
                );

        if (online && cfg.statusShowPlayerList.get() && !playerNames.isEmpty()) {
            String joined = String.join(", ", playerNames);
            if (joined.length() > 1000) {
                joined = joined.substring(0, 997) + "...";
            }
            builder.addField(cfg.statusPlayerListFieldLabel.get(), joined, false);
        }

        String footer = cfg.statusFooterText.get();
        if (footer != null && !footer.isBlank()) {
            builder.footer(footer, "");
        }
        if (cfg.statusShowTimestamp.get()) {
            builder.timestamp(Instant.now());
        }

        DiscordEmbed embed = builder.build();
        String configuredMessageId = cfg.statusMessageId.get() == null ? "" : cfg.statusMessageId.get().trim();
        String targetMessageId = !configuredMessageId.isEmpty()
                ? configuredMessageId
                : stateStore.getStatusMessageId(channelId);

        if (!targetMessageId.isEmpty()) {
            DiscordRestClient.EditResult result = restClient.editMessage(token, channelId, targetMessageId, embed);
            if (result == DiscordRestClient.EditResult.SUCCESS) {
                return;
            }
            if (result == DiscordRestClient.EditResult.NOT_FOUND && configuredMessageId.isEmpty()) {
                LOGGER.info("Status embed message {} not found (404); recreating.", targetMessageId);
                stateStore.clearStatusMessage();
            } else {
                return;
            }
        }

        Optional<String> createdId = restClient.sendMessage(token, channelId, "", embed, false);
        if (createdId.isPresent() && configuredMessageId.isEmpty()) {
            stateStore.setStatusMessage(channelId, createdId.get());
        }
    }

    private void sendStartupEmbed() {
        DiscordLinkConfig cfg = DiscordLinkConfig.INSTANCE;
        String token = cfg.getBotToken();
        String channelId = cfg.resolveStartupChannelId();
        if (token.isEmpty() || channelId.isEmpty()) {
            return;
        }

        MinecraftServer srv = this.server;
        String serverName = cfg.statusServerName.get();
        String mcVersion = srv != null ? srv.getServerVersion() : "1.21.1";
        String onlineCount = srv != null ? String.valueOf(srv.getPlayerCount()) : "0";
        String maxPlayers = srv != null ? String.valueOf(srv.getMaxPlayers()) : "0";

        DiscordEmbed.Builder builder = DiscordEmbed.builder()
                .title(expandPlaceholders(cfg.startupTitle.get(), serverName, mcVersion, onlineCount, maxPlayers))
                .description(expandPlaceholders(cfg.startupDescription.get(), serverName, mcVersion, onlineCount, maxPlayers))
                .color(DiscordLinkConfig.parseHexColor(cfg.startupColor.get(), 0x5865F2))
                .url(cfg.startupUrl.get())
                .author(
                        expandPlaceholders(cfg.startupAuthorName.get(), serverName, mcVersion, onlineCount, maxPlayers),
                        cfg.startupAuthorIconUrl.get()
                )
                .thumbnailUrl(cfg.startupThumbnailUrl.get())
                .imageUrl(cfg.startupImageUrl.get())
                .footer(
                        expandPlaceholders(cfg.startupFooterText.get(), serverName, mcVersion, onlineCount, maxPlayers),
                        cfg.startupFooterIconUrl.get()
                );

        if (cfg.startupShowTimestamp.get()) {
            builder.timestamp(Instant.now());
        }

        for (String rawField : cfg.startupFields.get()) {
            if (rawField == null || rawField.isBlank()) {
                continue;
            }
            String[] parts = rawField.split("\\|", 3);
            if (parts.length < 2) {
                continue;
            }
            String name = expandPlaceholders(parts[0].trim(), serverName, mcVersion, onlineCount, maxPlayers);
            String value = expandPlaceholders(parts[1].trim(), serverName, mcVersion, onlineCount, maxPlayers);
            boolean inline = parts.length >= 3 && Boolean.parseBoolean(parts[2].trim());
            builder.addField(name, value, inline);
        }

        String content = expandPlaceholders(cfg.startupContent.get(), serverName, mcVersion, onlineCount, maxPlayers);
        restClient.sendMessage(token, channelId, content, builder.build(), true);
    }

    private void onDiscordMessage(DiscordIncomingMessage msg) {
        MinecraftServer srv = this.server;
        DiscordLinkConfig cfg = DiscordLinkConfig.INSTANCE;
        if (srv == null || !cfg.chatEnabled.get() || !cfg.discordToMc.get()) {
            return;
        }
        String chatChannelId = cfg.resolveChatChannelId();
        if (chatChannelId.isEmpty() || !chatChannelId.equals(msg.channelId())) {
            return;
        }
        if (!gatewayClient.getBotUserId().isEmpty() && gatewayClient.getBotUserId().equals(msg.authorId())) {
            return;
        }
        if (cfg.ignoreBotMessages.get() && msg.bot()) {
            return;
        }

        StringBuilder body = new StringBuilder();
        if (msg.content() != null && !msg.content().isBlank()) {
            body.append(msg.content().trim());
        }
        if (!msg.attachmentNames().isEmpty()) {
            if (!body.isEmpty()) {
                body.append(" ");
            }
            for (String file : msg.attachmentNames()) {
                body.append("[添付: ").append(file).append("] ");
            }
        }
        String finalBody = body.toString().trim();
        if (finalBody.isEmpty()) {
            return;
        }

        String template = COLOR_CODE_PATTERN.matcher(cfg.discordToMcFormat.get()).replaceAll("§$1");
        String formatted = template
                .replace("{user}", msg.displayName())
                .replace("{username}", msg.username())
                .replace("{message}", finalBody);

        srv.execute(() -> srv.getPlayerList().broadcastSystemMessage(Component.literal(formatted), false));
    }

    private static String expandPlaceholders(String text, String serverName, String mcVersion, String online, String max) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        return text
                .replace("{server_name}", serverName)
                .replace("{mc_version}", mcVersion)
                .replace("{online}", online)
                .replace("{max}", max);
    }

    private synchronized void ensureExecutor() {
        if (executor == null || executor.isShutdown()) {
            executor = Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "Namatsuri-Discord-Worker");
                t.setDaemon(true);
                return t;
            });
        }
    }

    private void submitAsync(Runnable task) {
        synchronized (this) {
            if (executor == null || executor.isShutdown()) {
                return;
            }
            executor.execute(task);
        }
    }
}
