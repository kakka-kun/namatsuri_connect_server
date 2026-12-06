package com.namatsuri.discordlink.discord;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Optional;

/**
 * Java 21 標準の HttpClient を使用した Discord REST API v10 クライアント。
 */
public final class DiscordRestClient {
    private static final Logger LOGGER = LoggerFactory.getLogger(DiscordRestClient.class);
    private static final String BASE_URL = "https://discord.com/api/v10";
    private static final String DEFAULT_GATEWAY_URL = "wss://gateway.discord.gg/?v=10&encoding=json";
    private static final String USER_AGENT = "DiscordBot (https://github.com/namatsuri/discordlink, 1.0.0)";
    private static final Gson GSON = new Gson();

    private final HttpClient httpClient;
    private volatile Duration requestTimeout;

    public DiscordRestClient(int timeoutSeconds) {
        this.requestTimeout = Duration.ofSeconds(Math.max(3, timeoutSeconds));
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(this.requestTimeout)
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    public void setTimeoutSeconds(int timeoutSeconds) {
        this.requestTimeout = Duration.ofSeconds(Math.max(3, timeoutSeconds));
    }

    public String fetchGatewayUrl(String token) {
        if (token == null || token.isBlank()) {
            return DEFAULT_GATEWAY_URL;
        }
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(BASE_URL + "/gateway/bot"))
                    .timeout(requestTimeout)
                    .header("Authorization", "Bot " + token)
                    .header("User-Agent", USER_AGENT)
                    .GET()
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                JsonObject json = GSON.fromJson(response.body(), JsonObject.class);
                if (json != null && json.has("url")) {
                    String url = json.get("url").getAsString();
                    return url.contains("?") ? url + "&v=10&encoding=json" : url + "/?v=10&encoding=json";
                }
            } else {
                LOGGER.warn("Failed to fetch Discord gateway URL (HTTP {}): {}", response.statusCode(), response.body());
            }
        } catch (Exception e) {
            LOGGER.warn("Error fetching Discord gateway URL: {}", e.getMessage());
        }
        return DEFAULT_GATEWAY_URL;
    }

    public Optional<String> sendMessage(String token, String channelId, String content, DiscordEmbed embed, boolean allowMentions) {
        if (isBlank(token) || isBlank(channelId)) {
            return Optional.empty();
        }
        JsonObject payload = new JsonObject();
        if (!isBlank(content)) {
            payload.addProperty("content", content.length() > 2000 ? content.substring(0, 1997) + "..." : content);
        }
        if (embed != null) {
            JsonArray embeds = new JsonArray();
            embeds.add(embed.toJson());
            payload.add("embeds", embeds);
        }
        if (!allowMentions) {
            JsonObject allowedMentions = new JsonObject();
            allowedMentions.add("parse", new JsonArray());
            payload.add("allowed_mentions", allowedMentions);
        }

        HttpResponse<String> response = sendWithRateLimitRetry(
                "POST",
                BASE_URL + "/channels/" + channelId.trim() + "/messages",
                token,
                GSON.toJson(payload)
        );
        if (response == null) {
            return Optional.empty();
        }
        if (response.statusCode() >= 200 && response.statusCode() < 300) {
            try {
                JsonObject json = GSON.fromJson(response.body(), JsonObject.class);
                if (json != null && json.has("id")) {
                    return Optional.of(json.get("id").getAsString());
                }
            } catch (Exception e) {
                LOGGER.warn("Failed to parse sent message response: {}", e.getMessage());
            }
            return Optional.empty();
        }
        LOGGER.warn("Discord sendMessage failed (HTTP {}): {}", response.statusCode(), response.body());
        return Optional.empty();
    }

    public EditResult editMessage(String token, String channelId, String messageId, DiscordEmbed embed) {
        if (isBlank(token) || isBlank(channelId) || isBlank(messageId) || embed == null) {
            return EditResult.FAILED;
        }
        JsonObject payload = new JsonObject();
        JsonArray embeds = new JsonArray();
        embeds.add(embed.toJson());
        payload.add("embeds", embeds);

        HttpResponse<String> response = sendWithRateLimitRetry(
                "PATCH",
                BASE_URL + "/channels/" + channelId.trim() + "/messages/" + messageId.trim(),
                token,
                GSON.toJson(payload)
        );
        if (response == null) {
            return EditResult.FAILED;
        }
        int code = response.statusCode();
        if (code >= 200 && code < 300) {
            return EditResult.SUCCESS;
        }
        if (code == 404) {
            return EditResult.NOT_FOUND;
        }
        LOGGER.warn("Discord editMessage failed (HTTP {}): {}", code, response.body());
        return EditResult.FAILED;
    }

    private HttpResponse<String> sendWithRateLimitRetry(String method, String url, String token, String jsonBody) {
        for (int attempt = 0; attempt < 2; attempt++) {
            try {
                HttpRequest request = HttpRequest.newBuilder()
                        .uri(URI.create(url))
                        .timeout(requestTimeout)
                        .header("Authorization", "Bot " + token)
                        .header("User-Agent", USER_AGENT)
                        .header("Content-Type", "application/json")
                        .method(method, HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8))
                        .build();

                HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                if (response.statusCode() == 429 && attempt == 0) {
                    long waitMs = parseRetryAfterMs(response.body());
                    LOGGER.warn("Discord rate limit hit (429). Retrying after {} ms", waitMs);
                    Thread.sleep(waitMs);
                    continue;
                }
                return response;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return null;
            } catch (Exception e) {
                LOGGER.warn("Discord HTTP {} {} error: {}", method, url, e.getMessage());
                return null;
            }
        }
        return null;
    }

    private static long parseRetryAfterMs(String body) {
        try {
            JsonObject json = GSON.fromJson(body, JsonObject.class);
            if (json != null && json.has("retry_after")) {
                double seconds = json.get("retry_after").getAsDouble();
                long ms = (long) Math.ceil(seconds * 1000.0);
                return Math.max(1000L, Math.min(ms, 5000L));
            }
        } catch (Exception ignored) {
        }
        return 1500L;
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    public enum EditResult {
        SUCCESS,
        NOT_FOUND,
        FAILED
    }
}
