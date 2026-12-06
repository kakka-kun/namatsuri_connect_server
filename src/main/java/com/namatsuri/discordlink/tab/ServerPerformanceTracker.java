package com.namatsuri.discordlink.tab;

import net.minecraft.server.MinecraftServer;

/**
 * MinecraftServer のティック時間配列から MSPT と TPS を算出するユーティリティ。
 */
public final class ServerPerformanceTracker {
    private ServerPerformanceTracker() {
    }

    public static double getMspt(MinecraftServer server) {
        if (server == null) {
            return 0.0;
        }
        long[] times = server.getTickTimesNanos();
        if (times == null || times.length == 0) {
            return 0.0;
        }
        long sum = 0L;
        int count = 0;
        for (long t : times) {
            if (t > 0L) {
                sum += t;
                count++;
            }
        }
        if (count == 0) {
            return 0.0;
        }
        return (sum / (double) count) / 1_000_000.0;
    }

    public static double getTps(MinecraftServer server) {
        double mspt = getMspt(server);
        if (mspt <= 0.0) {
            return 20.0;
        }
        return Math.min(20.0, 1000.0 / mspt);
    }
}
