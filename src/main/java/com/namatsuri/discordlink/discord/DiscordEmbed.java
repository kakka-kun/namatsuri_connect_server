package com.namatsuri.discordlink.discord;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Discord Webhook/Bot API v10 向けの Embed モデル。
 */
public final class DiscordEmbed {
    private final String title;
    private final String description;
    private final String url;
    private final Integer color;
    private final Instant timestamp;
    private final String authorName;
    private final String authorIconUrl;
    private final String thumbnailUrl;
    private final String imageUrl;
    private final String footerText;
    private final String footerIconUrl;
    private final List<Field> fields;

    private DiscordEmbed(Builder builder) {
        this.title = builder.title;
        this.description = builder.description;
        this.url = builder.url;
        this.color = builder.color;
        this.timestamp = builder.timestamp;
        this.authorName = builder.authorName;
        this.authorIconUrl = builder.authorIconUrl;
        this.thumbnailUrl = builder.thumbnailUrl;
        this.imageUrl = builder.imageUrl;
        this.footerText = builder.footerText;
        this.footerIconUrl = builder.footerIconUrl;
        this.fields = List.copyOf(builder.fields);
    }

    public JsonObject toJson() {
        JsonObject obj = new JsonObject();
        if (isNotBlank(title)) {
            obj.addProperty("title", truncate(title, 256));
        }
        if (isNotBlank(description)) {
            obj.addProperty("description", truncate(description, 4096));
        }
        if (isNotBlank(url)) {
            obj.addProperty("url", url.trim());
        }
        if (color != null) {
            obj.addProperty("color", color & 0xFFFFFF);
        }
        if (timestamp != null) {
            obj.addProperty("timestamp", timestamp.toString());
        }
        if (isNotBlank(authorName)) {
            JsonObject author = new JsonObject();
            author.addProperty("name", truncate(authorName, 256));
            if (isNotBlank(authorIconUrl)) {
                author.addProperty("icon_url", authorIconUrl.trim());
            }
            obj.add("author", author);
        }
        if (isNotBlank(thumbnailUrl)) {
            JsonObject thumb = new JsonObject();
            thumb.addProperty("url", thumbnailUrl.trim());
            obj.add("thumbnail", thumb);
        }
        if (isNotBlank(imageUrl)) {
            JsonObject image = new JsonObject();
            image.addProperty("url", imageUrl.trim());
            obj.add("image", image);
        }
        if (isNotBlank(footerText)) {
            JsonObject footer = new JsonObject();
            footer.addProperty("text", truncate(footerText, 2048));
            if (isNotBlank(footerIconUrl)) {
                footer.addProperty("icon_url", footerIconUrl.trim());
            }
            obj.add("footer", footer);
        }
        if (!fields.isEmpty()) {
            JsonArray arr = new JsonArray();
            int count = 0;
            for (Field field : fields) {
                if (count >= 25) {
                    break;
                }
                if (isNotBlank(field.name()) && isNotBlank(field.value())) {
                    JsonObject f = new JsonObject();
                    f.addProperty("name", truncate(field.name(), 256));
                    f.addProperty("value", truncate(field.value(), 1024));
                    f.addProperty("inline", field.inline());
                    arr.add(f);
                    count++;
                }
            }
            if (!arr.isEmpty()) {
                obj.add("fields", arr);
            }
        }
        return obj;
    }

    public static Builder builder() {
        return new Builder();
    }

    private static boolean isNotBlank(String s) {
        return s != null && !s.isBlank();
    }

    private static String truncate(String s, int maxLen) {
        if (s == null) {
            return "";
        }
        return s.length() <= maxLen ? s : s.substring(0, Math.max(0, maxLen - 3)) + "...";
    }

    public record Field(String name, String value, boolean inline) {
    }

    public static final class Builder {
        private String title;
        private String description;
        private String url;
        private Integer color;
        private Instant timestamp;
        private String authorName;
        private String authorIconUrl;
        private String thumbnailUrl;
        private String imageUrl;
        private String footerText;
        private String footerIconUrl;
        private final List<Field> fields = new ArrayList<>();

        public Builder title(String title) {
            this.title = title;
            return this;
        }

        public Builder description(String description) {
            this.description = description;
            return this;
        }

        public Builder url(String url) {
            this.url = url;
            return this;
        }

        public Builder color(int color) {
            this.color = color;
            return this;
        }

        public Builder timestamp(Instant timestamp) {
            this.timestamp = timestamp;
            return this;
        }

        public Builder author(String name, String iconUrl) {
            this.authorName = name;
            this.authorIconUrl = iconUrl;
            return this;
        }

        public Builder thumbnailUrl(String thumbnailUrl) {
            this.thumbnailUrl = thumbnailUrl;
            return this;
        }

        public Builder imageUrl(String imageUrl) {
            this.imageUrl = imageUrl;
            return this;
        }

        public Builder footer(String text, String iconUrl) {
            this.footerText = text;
            this.footerIconUrl = iconUrl;
            return this;
        }

        public Builder addField(String name, String value, boolean inline) {
            this.fields.add(new Field(name, value, inline));
            return this;
        }

        public DiscordEmbed build() {
            return new DiscordEmbed(this);
        }
    }
}
