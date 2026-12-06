package com.namatsuri.discordlink.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * サーバーからクライアント側ビジュアルMOD (namatsuri_visual_client) へ演出発火を通知するペイロード。
 */
public record VisualTriggerPayload(
        String eventType,
        String title,
        String subtitle,
        int durationTicks,
        int accentColorRgb,
        boolean playEffects
) implements CustomPacketPayload {

    public static final String EVENT_START = "START_EVENT";
    public static final String EVENT_TELEPORT_FLASH = "TELEPORT_FLASH";
    public static final String EVENT_WELCOME = "WELCOME";
    public static final String EVENT_FIRST_WELCOME = "FIRST_WELCOME";
    public static final String EVENT_STOP = "STOP_EVENT";

    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("namatsuri_visual", "trigger");
    public static final CustomPacketPayload.Type<VisualTriggerPayload> TYPE = new CustomPacketPayload.Type<>(ID);

    public static final StreamCodec<FriendlyByteBuf, VisualTriggerPayload> STREAM_CODEC = StreamCodec.of(
            (buf, value) -> {
                buf.writeUtf(value.eventType(), 64);
                buf.writeUtf(value.title(), 512);
                buf.writeUtf(value.subtitle(), 512);
                buf.writeVarInt(value.durationTicks());
                buf.writeInt(value.accentColorRgb());
                buf.writeBoolean(value.playEffects());
            },
            buf -> new VisualTriggerPayload(
                    buf.readUtf(64),
                    buf.readUtf(512),
                    buf.readUtf(512),
                    buf.readVarInt(),
                    buf.readInt(),
                    buf.readBoolean()
            )
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
