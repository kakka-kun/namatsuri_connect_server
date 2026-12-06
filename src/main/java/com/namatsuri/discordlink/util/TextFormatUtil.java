package com.namatsuri.discordlink.util;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;

import java.util.List;

/**
 * レガシーカラーコード (&a〜&f, &k〜&o, &r) および RGB HEX (&#RRGGBB / <#RRGGBB>) を
 * Minecraft 1.21.1 の MutableComponent に変換するユーティリティ。
 */
public final class TextFormatUtil {
    private TextFormatUtil() {
    }

    public static MutableComponent parse(String input) {
        if (input == null || input.isEmpty()) {
            return Component.empty();
        }
        MutableComponent root = Component.empty();
        StringBuilder buffer = new StringBuilder();
        Style currentStyle = Style.EMPTY;

        int i = 0;
        int len = input.length();
        while (i < len) {
            char c = input.charAt(i);

            // <#RRGGBB>
            if (c == '<' && i + 8 < len && input.charAt(i + 1) == '#' && input.charAt(i + 8) == '>') {
                String hex = input.substring(i + 2, i + 8);
                Integer rgb = tryParseHex(hex);
                if (rgb != null) {
                    flushBuffer(root, buffer, currentStyle);
                    currentStyle = Style.EMPTY.withColor(TextColor.fromRgb(rgb));
                    i += 9;
                    continue;
                }
            }

            // &#RRGGBB
            if ((c == '&' || c == '§') && i + 7 < len && input.charAt(i + 1) == '#') {
                String hex = input.substring(i + 2, i + 8);
                Integer rgb = tryParseHex(hex);
                if (rgb != null) {
                    flushBuffer(root, buffer, currentStyle);
                    currentStyle = Style.EMPTY.withColor(TextColor.fromRgb(rgb));
                    i += 8;
                    continue;
                }
            }

            // &x / §x
            if ((c == '&' || c == '§') && i + 1 < len) {
                char code = Character.toLowerCase(input.charAt(i + 1));
                ChatFormatting formatting = ChatFormatting.getByCode(code);
                if (formatting != null) {
                    flushBuffer(root, buffer, currentStyle);
                    if (formatting == ChatFormatting.RESET) {
                        currentStyle = Style.EMPTY;
                    } else if (formatting.isColor()) {
                        currentStyle = Style.EMPTY.withColor(formatting);
                    } else {
                        currentStyle = applyFormat(currentStyle, formatting);
                    }
                    i += 2;
                    continue;
                }
            }

            buffer.append(c);
            i++;
        }

        flushBuffer(root, buffer, currentStyle);
        return root;
    }

    public static MutableComponent parseLines(List<? extends String> lines) {
        if (lines == null || lines.isEmpty()) {
            return Component.empty();
        }
        MutableComponent result = Component.empty();
        for (int i = 0; i < lines.size(); i++) {
            if (i > 0) {
                result.append(Component.literal("\n"));
            }
            String line = lines.get(i);
            if (line != null && !line.isEmpty()) {
                result.append(parse(line));
            }
        }
        return result;
    }

    public static String formatPingColored(int pingMs, int goodThreshold, int warnThreshold) {
        int clamped = Math.max(0, pingMs);
        String color;
        if (clamped < goodThreshold) {
            color = "&a";
        } else if (clamped < warnThreshold) {
            color = "&e";
        } else {
            color = "&c";
        }
        return color + clamped + "ms";
    }

    public static String formatElapsed(long totalSeconds) {
        long sec = Math.max(0L, totalSeconds);
        long hours = sec / 3600L;
        long minutes = (sec % 3600L) / 60L;
        long seconds = sec % 60L;
        if (hours > 0) {
            return String.format("%02d:%02d:%02d", hours, minutes, seconds);
        }
        return String.format("%02d:%02d", minutes, seconds);
    }

    private static void flushBuffer(MutableComponent root, StringBuilder buffer, Style style) {
        if (buffer.isEmpty()) {
            return;
        }
        root.append(Component.literal(buffer.toString()).withStyle(style));
        buffer.setLength(0);
    }

    private static Integer tryParseHex(String hex) {
        if (hex.length() != 6) {
            return null;
        }
        try {
            return Integer.parseInt(hex, 16) & 0xFFFFFF;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Style applyFormat(Style base, ChatFormatting fmt) {
        return switch (fmt) {
            case OBFUSCATED -> base.withObfuscated(true);
            case BOLD -> base.withBold(true);
            case STRIKETHROUGH -> base.withStrikethrough(true);
            case UNDERLINE -> base.withUnderlined(true);
            case ITALIC -> base.withItalic(true);
            default -> base;
        };
    }
}
