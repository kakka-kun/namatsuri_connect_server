package com.namatsuri.discordlink.ime;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Google Input Tools (Transliterate API) を利用してひらがなを漢字・カタカナ混じり文へ変換するクライアント。
 */
public final class GoogleImeClient {
    private static final Logger LOGGER = LoggerFactory.getLogger(GoogleImeClient.class);
    private static final String ENDPOINT = "https://www.google.com/transliterate?langpair=ja-Hira|ja&text=";

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(3))
            .build();

    private final Map<String, String> cache = Collections.synchronizedMap(
            new LinkedHashMap<>(256, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, String> eldest) {
                    return size() > 256;
                }
            }
    );

    public String transliterate(String hiragana, int timeoutMs) {
        if (hiragana == null || hiragana.isEmpty()) {
            return "";
        }
        String cached = cache.get(hiragana);
        if (cached != null) {
            return cached;
        }
        try {
            String encoded = URLEncoder.encode(hiragana, StandardCharsets.UTF_8);
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(ENDPOINT + encoded))
                    .timeout(Duration.ofMillis(Math.clamp(timeoutMs, 500, 10000)))
                    .header("User-Agent", "Mozilla/5.0")
                    .GET()
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() != 200 || response.body() == null || response.body().isBlank()) {
                LOGGER.debug("Google IME returned HTTP {}", response.statusCode());
                return hiragana;
            }

            JsonArray root = JsonParser.parseString(response.body()).getAsJsonArray();
            StringBuilder sb = new StringBuilder();
            for (JsonElement elem : root) {
                if (!elem.isJsonArray()) {
                    continue;
                }
                JsonArray seg = elem.getAsJsonArray();
                if (seg.size() >= 2 && seg.get(1).isJsonArray() && !seg.get(1).getAsJsonArray().isEmpty()) {
                    sb.append(seg.get(1).getAsJsonArray().get(0).getAsString());
                } else if (!seg.isEmpty()) {
                    sb.append(seg.get(0).getAsString());
                }
            }
            String result = sb.toString();
            if (!result.isEmpty()) {
                cache.put(hiragana, result);
                return result;
            }
        } catch (Exception e) {
            LOGGER.debug("Google IME transliterate failed, falling back to hiragana: {}", e.getMessage());
        }
        return hiragana;
    }
}
