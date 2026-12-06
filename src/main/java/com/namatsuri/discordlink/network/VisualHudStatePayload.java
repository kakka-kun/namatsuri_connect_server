package com.namatsuri.discordlink.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/**
 * サーバーからクライアント側ビジュアルMODへイベントHUD状態を同期するペイロード。
 */
public record VisualHudStatePayload(
        boolean active,
        String headerTitle,
        String statusBadge,
        int onlinePlayers,
        int maxPlayers,
        long elapsedSeconds,
        List<String> lines,
        int accentColorRgb
) implements CustomPacketPayload {

    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("namatsuri_visual", "hud_state");
    public static final CustomPacketPayload.Type<VisualHudStatePayload> TYPE = new CustomPacketPayload.Type<>(ID);

    public static final StreamCodec<FriendlyByteBuf, VisualHudStatePayload> STREAM_CODEC = StreamCodec.of(
            (buf, value) -> {
                buf.writeBoolean(value.active());
                buf.writeUtf(value.headerTitle(), 256);
                buf.writeUtf(value.statusBadge(), 64);
                buf.writeVarInt(value.onlinePlayers());
                buf.writeVarInt(value.maxPlayers());
                buf.writeVarLong(value.elapsedSeconds());
                List<String> safeLines = value.lines() == null ? List.of() : value.lines();
                int count = Math.min(12, safeLines.size());
                buf.writeVarInt(count);
                for (int i = 0; i < count; i++) {
                    String line = safeLines.get(i);
                    buf.writeUtf(line == null ? "" : line, 256);
                }
                buf.writeInt(value.accentColorRgb());
            },
            buf -> {
                boolean active = buf.readBoolean();
                String headerTitle = buf.readUtf(256);
                String statusBadge = buf.readUtf(64);
                int online = buf.readVarInt();
                int max = buf.readVarInt();
                long elapsed = buf.readVarLong();
                int count = Math.min(12, Math.max(0, buf.readVarInt()));
                List<String> lines = new ArrayList<>(count);
                for (int i = 0; i < count; i++) {
                    lines.add(buf.readUtf(256));
                }
                int accent = buf.readInt();
                return new VisualHudStatePayload(active, headerTitle, statusBadge, online, max, elapsed, lines, accent);
            }
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
