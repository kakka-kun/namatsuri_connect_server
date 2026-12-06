package com.namatsuri.discordlink.discord;

import java.util.List;

/**
 * Discord Gateway (MESSAGE_CREATE) から受信したメッセージ情報。
 */
public record DiscordIncomingMessage(
        String messageId,
        String channelId,
        String authorId,
        String username,
        String displayName,
        boolean bot,
        String content,
        List<String> attachmentNames
) {
}
