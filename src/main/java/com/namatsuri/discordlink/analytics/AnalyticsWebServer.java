package com.namatsuri.discordlink.analytics;

import com.namatsuri.discordlink.config.DiscordLinkConfig;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * ローカル環境向けの超軽量 HTTP サーバー (com.sun.net.httpserver.HttpServer)。
 * 事前キャッシュされた HTML と JSON byte[] を返すだけで、Minecraft サーバースレッドへ負荷をかけません。
 */
public final class AnalyticsWebServer {
    private static final Logger LOGGER = LoggerFactory.getLogger(AnalyticsWebServer.class);
    private static final AnalyticsWebServer INSTANCE = new AnalyticsWebServer();
    private static final String DASHBOARD_RESOURCE = "/assets/namatsuri_discord/web/dashboard.html";

    private HttpServer httpServer;
    private ExecutorService httpExecutor;
    private byte[] cachedDashboardHtml;
    private String boundHost = "";
    private int boundPort = -1;

    private AnalyticsWebServer() {
    }

    public static AnalyticsWebServer getInstance() {
        return INSTANCE;
    }

    public synchronized void start() {
        if (!DiscordLinkConfig.SPEC.isLoaded() || !DiscordLinkConfig.INSTANCE.analyticsEnabled.get()) {
            return;
        }
        if (httpServer != null) {
            return;
        }

        DiscordLinkConfig cfg = DiscordLinkConfig.INSTANCE;
        String host = cfg.analyticsHost.get() == null || cfg.analyticsHost.get().isBlank()
                ? "127.0.0.1"
                : cfg.analyticsHost.get().trim();
        int port = cfg.analyticsPort.get();

        this.cachedDashboardHtml = loadDashboardHtml();

        try {
            HttpServer srv = HttpServer.create(new InetSocketAddress(host, port), 16);
            srv.createContext("/", this::handleRoot);
            srv.createContext("/api/analytics", this::handleApiAnalytics);

            ExecutorService exec = Executors.newFixedThreadPool(2, r -> {
                Thread t = new Thread(r, "Namatsuri-Analytics-HTTP");
                t.setDaemon(true);
                return t;
            });
            srv.setExecutor(exec);
            srv.start();

            this.httpServer = srv;
            this.httpExecutor = exec;
            this.boundHost = host;
            this.boundPort = port;
            LOGGER.info("Web Analytics Dashboard started: http://{}:{}/", host, port);
        } catch (IOException e) {
            LOGGER.warn("Failed to start Web Analytics Dashboard on {}:{}: {}", host, port, e.getMessage());
        }
    }

    public synchronized void stop() {
        if (httpServer != null) {
            httpServer.stop(0);
            httpServer = null;
        }
        if (httpExecutor != null) {
            httpExecutor.shutdownNow();
            httpExecutor = null;
        }
        boundHost = "";
        boundPort = -1;
    }

    public synchronized void restartIfNeeded() {
        if (!DiscordLinkConfig.SPEC.isLoaded()) {
            return;
        }
        DiscordLinkConfig cfg = DiscordLinkConfig.INSTANCE;
        boolean enabled = cfg.analyticsEnabled.get();
        String targetHost = cfg.analyticsHost.get() == null || cfg.analyticsHost.get().isBlank()
                ? "127.0.0.1"
                : cfg.analyticsHost.get().trim();
        int targetPort = cfg.analyticsPort.get();

        if (!enabled) {
            stop();
            return;
        }
        if (httpServer == null || !targetHost.equals(boundHost) || targetPort != boundPort) {
            stop();
            start();
        }
    }

    public synchronized boolean isRunning() {
        return httpServer != null;
    }

    public synchronized String getUrl() {
        if (httpServer == null) {
            return "";
        }
        return "http://" + boundHost + ":" + boundPort + "/";
    }

    private void handleRoot(HttpExchange exchange) throws IOException {
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendBytes(exchange, 405, "text/plain; charset=utf-8", "Method Not Allowed".getBytes(StandardCharsets.UTF_8), "no-store");
            return;
        }
        String path = exchange.getRequestURI().getPath();
        if (!"/".equals(path) && !"/index.html".equals(path)) {
            sendBytes(exchange, 404, "text/plain; charset=utf-8", "Not Found".getBytes(StandardCharsets.UTF_8), "no-store");
            return;
        }
        sendBytes(exchange, 200, "text/html; charset=utf-8", cachedDashboardHtml, "no-cache");
    }

    private void handleApiAnalytics(HttpExchange exchange) throws IOException {
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendBytes(exchange, 405, "text/plain; charset=utf-8", "Method Not Allowed".getBytes(StandardCharsets.UTF_8), "no-store");
            return;
        }
        exchange.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
        byte[] json = AnalyticsCollector.getInstance().getCachedJsonBytes();
        sendBytes(exchange, 200, "application/json; charset=utf-8", json, "no-store");
    }

    private static void sendBytes(HttpExchange exchange, int status, String contentType, byte[] body, String cacheControl) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.getResponseHeaders().set("Cache-Control", cacheControl);
        exchange.sendResponseHeaders(status, body.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(body);
        }
    }

    private static byte[] loadDashboardHtml() {
        try (InputStream is = AnalyticsWebServer.class.getResourceAsStream(DASHBOARD_RESOURCE)) {
            if (is != null) {
                return is.readAllBytes();
            }
        } catch (IOException e) {
            LOGGER.warn("Failed to load dashboard.html resource: {}", e.getMessage());
        }
        String fallback = "<!doctype html><html><body style='background:#0b1020;color:#fff;font-family:sans-serif;padding:32px'><h2>Namatsuri Analytics</h2><p>dashboard.html resource not found. API: <a href='/api/analytics'>/api/analytics</a></p></body></html>";
        return fallback.getBytes(StandardCharsets.UTF_8);
    }
}
