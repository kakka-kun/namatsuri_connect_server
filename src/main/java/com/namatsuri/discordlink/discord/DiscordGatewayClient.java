package com.namatsuri.discordlink.discord;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Java 21 標準の WebSocket を使用した Discord Gateway v10 クライアント。
 * GUILD_MESSAGES (1 << 9) | MESSAGE_CONTENT (1 << 15) = 33280 を購読します。
 */
public final class DiscordGatewayClient {
    private static final Logger LOGGER = LoggerFactory.getLogger(DiscordGatewayClient.class);
    private static final int INTENTS = (1 << 9) | (1 << 15);
    private static final Gson GSON = new Gson();

    private final DiscordRestClient restClient;
    private final Consumer<DiscordIncomingMessage> messageConsumer;
    private final HttpClient httpClient;

    private ScheduledExecutorService scheduler;
    private volatile boolean running = false;
    private volatile String token = "";
    private volatile WebSocket webSocket;
    private volatile ScheduledFuture<?> heartbeatTask;
    private volatile ScheduledFuture<?> reconnectTask;

    private volatile Integer lastSequence = null;
    private volatile String sessionId = null;
    private volatile String resumeGatewayUrl = null;
    private volatile String botUserId = "";
    private volatile boolean heartbeatAckReceived = true;
    private volatile int reconnectBackoffSeconds = 2;

    public DiscordGatewayClient(DiscordRestClient restClient, Consumer<DiscordIncomingMessage> messageConsumer) {
        this.restClient = restClient;
        this.messageConsumer = messageConsumer;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
    }

    public synchronized void start(String botToken) {
        if (botToken == null || botToken.isBlank()) {
            return;
        }
        if (running && botToken.equals(this.token)) {
            return;
        }
        stop();
        this.token = botToken.trim();
        this.running = true;
        this.reconnectBackoffSeconds = 2;
        ensureScheduler();
        connect(false);
    }

    public synchronized void stop() {
        running = false;
        cancelTasks();
        WebSocket ws = this.webSocket;
        this.webSocket = null;
        if (ws != null) {
            try {
                ws.sendClose(WebSocket.NORMAL_CLOSURE, "Server stopping");
            } catch (Exception ignored) {
            }
        }
        if (scheduler != null) {
            scheduler.shutdownNow();
            scheduler = null;
        }
        sessionId = null;
        lastSequence = null;
        resumeGatewayUrl = null;
    }

    public boolean isConnected() {
        return running && webSocket != null;
    }

    public String getBotUserId() {
        return botUserId;
    }

    private void ensureScheduler() {
        if (scheduler == null || scheduler.isShutdown()) {
            scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "Namatsuri-Discord-Gateway");
                t.setDaemon(true);
                return t;
            });
        }
    }

    private void cancelTasks() {
        if (heartbeatTask != null) {
            heartbeatTask.cancel(false);
            heartbeatTask = null;
        }
        if (reconnectTask != null) {
            reconnectTask.cancel(false);
            reconnectTask = null;
        }
    }

    private void connect(boolean useResumeUrl) {
        if (!running) {
            return;
        }
        String gatewayUrl = (useResumeUrl && resumeGatewayUrl != null && !resumeGatewayUrl.isBlank())
                ? resumeGatewayUrl
                : restClient.fetchGatewayUrl(token);

        LOGGER.info("Connecting to Discord Gateway...");
        httpClient.newWebSocketBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .buildAsync(URI.create(gatewayUrl), new GatewayListener())
                .whenComplete((ws, err) -> {
                    if (err != null) {
                        LOGGER.warn("Failed to connect to Discord Gateway: {}", err.getMessage());
                        scheduleReconnect(false);
                    } else if (!running) {
                        ws.sendClose(WebSocket.NORMAL_CLOSURE, "Stopped");
                    } else {
                        this.webSocket = ws;
                    }
                });
    }

    private void scheduleReconnect(boolean resume) {
        if (!running) {
            return;
        }
        cancelTasks();
        int delay = reconnectBackoffSeconds;
        reconnectBackoffSeconds = Math.min(60, reconnectBackoffSeconds * 2);
        ensureScheduler();
        reconnectTask = scheduler.schedule(() -> connect(resume), delay, TimeUnit.SECONDS);
        LOGGER.info("Scheduled Discord Gateway reconnect in {}s", delay);
    }

    private void startHeartbeat(long intervalMs) {
        if (heartbeatTask != null) {
            heartbeatTask.cancel(false);
        }
        heartbeatAckReceived = true;
        ensureScheduler();
        heartbeatTask = scheduler.scheduleAtFixedRate(() -> {
            if (!running || webSocket == null) {
                return;
            }
            if (!heartbeatAckReceived) {
                LOGGER.warn("Discord Gateway heartbeat ACK missed; reconnecting...");
                WebSocket ws = webSocket;
                webSocket = null;
                try {
                    ws.abort();
                } catch (Exception ignored) {
                }
                scheduleReconnect(true);
                return;
            }
            heartbeatAckReceived = false;
            sendHeartbeat();
        }, intervalMs, intervalMs, TimeUnit.MILLISECONDS);
    }

    private void sendHeartbeat() {
        WebSocket ws = this.webSocket;
        if (ws == null) {
            return;
        }
        JsonObject payload = new JsonObject();
        payload.addProperty("op", 1);
        if (lastSequence != null) {
            payload.addProperty("d", lastSequence);
        } else {
            payload.add("d", com.google.gson.JsonNull.INSTANCE);
        }
        ws.sendText(GSON.toJson(payload), true);
    }

    private void sendIdentifyOrResume() {
        WebSocket ws = this.webSocket;
        if (ws == null) {
            return;
        }
        if (sessionId != null && lastSequence != null) {
            JsonObject d = new JsonObject();
            d.addProperty("token", token);
            d.addProperty("session_id", sessionId);
            d.addProperty("seq", lastSequence);

            JsonObject payload = new JsonObject();
            payload.addProperty("op", 6);
            payload.add("d", d);
            ws.sendText(GSON.toJson(payload), true);
            return;
        }

        JsonObject props = new JsonObject();
        props.addProperty("os", System.getProperty("os.name", "linux"));
        props.addProperty("browser", "namatsuri_discord");
        props.addProperty("device", "namatsuri_discord");

        JsonObject d = new JsonObject();
        d.addProperty("token", token);
        d.addProperty("intents", INTENTS);
        d.add("properties", props);

        JsonObject payload = new JsonObject();
        payload.addProperty("op", 2);
        payload.add("d", d);
        ws.sendText(GSON.toJson(payload), true);
    }

    private void handlePayload(String rawJson) {
        try {
            JsonObject payload = GSON.fromJson(rawJson, JsonObject.class);
            if (payload == null || !payload.has("op")) {
                return;
            }
            if (payload.has("s") && !payload.get("s").isJsonNull()) {
                lastSequence = payload.get("s").getAsInt();
            }

            int op = payload.get("op").getAsInt();
            switch (op) {
                case 0 -> handleDispatch(payload);
                case 1 -> sendHeartbeat();
                case 7 -> {
                    LOGGER.info("Discord Gateway requested reconnect (OP 7)");
                    WebSocket ws = webSocket;
                    webSocket = null;
                    if (ws != null) {
                        ws.sendClose(WebSocket.NORMAL_CLOSURE, "Reconnect");
                    }
                    scheduleReconnect(true);
                }
                case 9 -> {
                    boolean resumable = payload.has("d") && !payload.get("d").isJsonNull() && payload.get("d").getAsBoolean();
                    LOGGER.warn("Discord Gateway Invalid Session (resumable={})", resumable);
                    if (!resumable) {
                        sessionId = null;
                        lastSequence = null;
                    }
                    scheduleReconnect(resumable);
                }
                case 10 -> {
                    JsonObject d = payload.getAsJsonObject("d");
                    long interval = d.get("heartbeat_interval").getAsLong();
                    startHeartbeat(interval);
                    sendIdentifyOrResume();
                }
                case 11 -> heartbeatAckReceived = true;
                default -> {
                }
            }
        } catch (Exception e) {
            LOGGER.warn("Failed to handle Discord Gateway payload: {}", e.getMessage());
        }
    }

    private void handleDispatch(JsonObject payload) {
        if (!payload.has("t") || payload.get("t").isJsonNull()) {
            return;
        }
        String eventName = payload.get("t").getAsString();
        JsonObject d = payload.has("d") && payload.get("d").isJsonObject() ? payload.getAsJsonObject("d") : null;
        if (d == null) {
            return;
        }

        switch (eventName) {
            case "READY" -> {
                reconnectBackoffSeconds = 2;
                if (d.has("session_id")) {
                    sessionId = d.get("session_id").getAsString();
                }
                if (d.has("resume_gateway_url")) {
                    String url = d.get("resume_gateway_url").getAsString();
                    resumeGatewayUrl = url.contains("?") ? url + "&v=10&encoding=json" : url + "/?v=10&encoding=json";
                }
                if (d.has("user") && d.get("user").isJsonObject()) {
                    JsonObject user = d.getAsJsonObject("user");
                    if (user.has("id")) {
                        botUserId = user.get("id").getAsString();
                    }
                }
                LOGGER.info("Discord Gateway READY (botUserId={})", botUserId);
            }
            case "RESUMED" -> {
                reconnectBackoffSeconds = 2;
                LOGGER.info("Discord Gateway RESUMED");
            }
            case "MESSAGE_CREATE" -> {
                DiscordIncomingMessage msg = parseIncomingMessage(d);
                if (msg != null) {
                    messageConsumer.accept(msg);
                }
            }
            default -> {
            }
        }
    }

    private static DiscordIncomingMessage parseIncomingMessage(JsonObject d) {
        String id = getString(d, "id");
        String channelId = getString(d, "channel_id");
        String content = getString(d, "content");

        JsonObject author = d.has("author") && d.get("author").isJsonObject() ? d.getAsJsonObject("author") : null;
        if (author == null) {
            return null;
        }
        String authorId = getString(author, "id");
        String username = getString(author, "username");
        String globalName = getString(author, "global_name");
        boolean bot = author.has("bot") && !author.get("bot").isJsonNull() && author.get("bot").getAsBoolean();

        String nick = "";
        if (d.has("member") && d.get("member").isJsonObject()) {
            nick = getString(d.getAsJsonObject("member"), "nick");
        }
        String displayName = !nick.isEmpty() ? nick : (!globalName.isEmpty() ? globalName : username);

        List<String> attachments = new ArrayList<>();
        if (d.has("attachments") && d.get("attachments").isJsonArray()) {
            JsonArray arr = d.getAsJsonArray("attachments");
            for (JsonElement el : arr) {
                if (el.isJsonObject()) {
                    String filename = getString(el.getAsJsonObject(), "filename");
                    if (!filename.isEmpty()) {
                        attachments.add(filename);
                    }
                }
            }
        }

        return new DiscordIncomingMessage(id, channelId, authorId, username, displayName, bot, content, attachments);
    }

    private static String getString(JsonObject obj, String key) {
        if (obj == null || !obj.has(key) || obj.get(key).isJsonNull()) {
            return "";
        }
        return obj.get(key).getAsString();
    }

    private final class GatewayListener implements WebSocket.Listener {
        private final StringBuilder textBuffer = new StringBuilder();

        @Override
        public void onOpen(WebSocket ws) {
            ws.request(1);
        }

        @Override
        public CompletionStage<?> onText(WebSocket ws, CharSequence data, boolean last) {
            textBuffer.append(data);
            if (last) {
                String fullPayload = textBuffer.toString();
                textBuffer.setLength(0);
                handlePayload(fullPayload);
            }
            ws.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onPong(WebSocket ws, ByteBuffer message) {
            ws.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onClose(WebSocket ws, int statusCode, String reason) {
            LOGGER.warn("Discord Gateway closed ({}: {})", statusCode, reason);
            if (webSocket == ws) {
                webSocket = null;
            }
            if (!running) {
                return null;
            }
            if (isFatalCloseCode(statusCode)) {
                running = false;
                if (statusCode == 4004) {
                    LOGGER.error("Discord Bot Token が無効です (4004)。config/namatsuri_discord-common.toml の botToken を確認してください。");
                } else if (statusCode == 4014) {
                    LOGGER.error("Discord Gateway Disallowed Intents (4014)。Discord Developer Portal で Bot の「Message Content Intent」を有効にしてください。");
                } else {
                    LOGGER.error("Discord Gateway fatal close code {}. Reconnect stopped.", statusCode);
                }
                return null;
            }
            scheduleReconnect(statusCode != 4007 && statusCode != 4009);
            return null;
        }

        @Override
        public void onError(WebSocket ws, Throwable error) {
            LOGGER.warn("Discord Gateway error: {}", error.getMessage());
            if (webSocket == ws) {
                webSocket = null;
            }
            scheduleReconnect(true);
        }

        private boolean isFatalCloseCode(int code) {
            return code == 4004 || code == 4010 || code == 4011 || code == 4012 || code == 4013 || code == 4014;
        }
    }
}
