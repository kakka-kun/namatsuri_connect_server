package com.namatsuri.discordlink.ime;

import com.namatsuri.discordlink.bridge.DiscordBridgeManager;
import com.namatsuri.discordlink.config.DiscordLinkConfig;
import com.namatsuri.discordlink.config.StateStore;
import com.namatsuri.discordlink.util.TextFormatUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.ServerChatEvent;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * チャットのローマ字→ひらがな→Google IME漢字変換を非同期処理し、
 * Minecraftチャット・Discord連携の両方へ反映するマネージャー。
 */
public final class ChatImeManager {
    private static final ChatImeManager INSTANCE = new ChatImeManager();

    private final GoogleImeClient googleImeClient = new GoogleImeClient();
    private ExecutorService executor;

    private ChatImeManager() {
    }

    public static ChatImeManager getInstance() {
        return INSTANCE;
    }

    public synchronized void onServerStarted() {
        ensureExecutor();
    }

    public synchronized void onServerStopping() {
        if (executor != null) {
            executor.shutdownNow();
            executor = null;
        }
    }

    private synchronized ExecutorService ensureExecutor() {
        if (executor == null || executor.isShutdown()) {
            executor = Executors.newFixedThreadPool(2, r -> {
                Thread t = new Thread(r, "Namatsuri-IME");
                t.setDaemon(true);
                return t;
            });
        }
        return executor;
    }

    public void onServerChat(ServerChatEvent event) {
        ServerPlayer player = event.getPlayer();
        String raw = event.getRawText();
        if (player == null || raw == null) {
            return;
        }

        DiscordLinkConfig cfg = DiscordLinkConfig.INSTANCE;
        StateStore store = StateStore.getInstance();

        if (!cfg.imeEnabled.get() || !store.isImeEnabledFor(player.getUUID())) {
            DiscordBridgeManager.getInstance().onMinecraftChat(player, raw);
            return;
        }

        String prefix = cfg.imeBypassPrefix.get();
        if (prefix != null && !prefix.isEmpty() && raw.startsWith(prefix) && raw.length() > prefix.length()) {
            String stripped = raw.substring(prefix.length());
            event.setMessage(Component.literal(stripped));
            DiscordBridgeManager.getInstance().onMinecraftChat(player, stripped);
            return;
        }

        if (!RomajiConverter.shouldConvert(raw)) {
            DiscordBridgeManager.getInstance().onMinecraftChat(player, raw);
            return;
        }

        String hiragana = RomajiConverter.toHiragana(raw);
        if (!RomajiConverter.containsJapaneseKana(hiragana) || hiragana.equals(raw)) {
            DiscordBridgeManager.getInstance().onMinecraftChat(player, raw);
            return;
        }

        boolean useKanji = cfg.imeKanjiEnabled.get() && store.isImeKanjiEnabledFor(player.getUUID());
        if (!useKanji) {
            event.setMessage(buildChatComponent(raw, hiragana, cfg));
            DiscordBridgeManager.getInstance().onMinecraftChat(player, buildDiscordText(raw, hiragana, cfg));
            return;
        }

        MinecraftServer server = player.getServer();
        if (server == null) {
            event.setMessage(buildChatComponent(raw, hiragana, cfg));
            DiscordBridgeManager.getInstance().onMinecraftChat(player, buildDiscordText(raw, hiragana, cfg));
            return;
        }

        event.setCanceled(true);
        int timeoutMs = cfg.imeTimeoutMs.get();
        ensureExecutor().execute(() -> {
            String converted = googleImeClient.transliterate(hiragana, timeoutMs);
            server.execute(() -> {
                Component msgComp = buildChatComponent(raw, converted, cfg);
                Component fullLine = Component.translatable("chat.type.text", player.getDisplayName(), msgComp);
                server.getPlayerList().broadcastSystemMessage(fullLine, false);
                DiscordBridgeManager.getInstance().onMinecraftChat(player, buildDiscordText(raw, converted, cfg));
            });
        });
    }

    private static Component buildChatComponent(String original, String converted, DiscordLinkConfig cfg) {
        String mode = cfg.imeDisplayMode.get().trim().toUpperCase();
        String inlineTemplate = cfg.imeInlineFormat.get();
        String hoverTemplate = cfg.imeHoverTextFormat.get();

        MutableComponent base = switch (mode) {
            case "CONVERTED_ONLY", "HOVER" -> Component.literal(converted);
            default -> renderTemplateSafe(inlineTemplate, original, converted);
        };

        if ("BOTH".equals(mode) || "HOVER".equals(mode)) {
            String hoverRaw = hoverTemplate
                    .replace("{original}", original)
                    .replace("{converted}", converted);
            Component hoverComp = TextFormatUtil.parse(hoverRaw);
            base = base.withStyle(style -> style.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, hoverComp)));
        }
        return base;
    }

    private static String buildDiscordText(String original, String converted, DiscordLinkConfig cfg) {
        String template = cfg.imeDiscordFormat.get();
        if (template == null || template.isEmpty()) {
            return original + "(" + converted + ")";
        }
        return template.replace("{original}", original).replace("{converted}", converted);
    }

    private static MutableComponent renderTemplateSafe(String template, String original, String converted) {
        if (template == null || template.isEmpty()) {
            return Component.literal(original + "(" + converted + ")");
        }
        return Component.literal(
                template.replace("{original}", original).replace("{converted}", converted)
        );
    }
}
