package com.textrpg.web;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.textrpg.game.Session;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.Executors;

/**
 * 最简 Web 壳：JDK 自带的 HttpServer，不引第三方依赖。
 * <p>
 * 三个端点：
 * <ul>
 *   <li>{@code GET /} —— 页面</li>
 *   <li>{@code POST /api/command} —— 请求体是命令原文，返回文本行</li>
 *   <li>{@code POST /api/reset} —— 重建世界</li>
 * </ul>
 * 业务失败（找不到目标等）也返回 200 + 文本，只有服务器自身出错才用 5xx。
 * <p>
 * {@link Session} 不是线程安全的，所以执行器固定为单线程。
 */
public final class WebServer {

    private static final String INDEX = "/index.html";

    private final Session session;
    private HttpServer server;

    public WebServer(Session session) {
        this.session = session;
    }

    public void start(int port) throws IOException {
        // 绑回环而不是 0.0.0.0：本地游戏不需要局域网访问，也避免 Windows 防火墙弹窗。
        // port = 0 表示由系统分配一个空闲端口。
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), 0);
        server.createContext("/", this::route);
        server.setExecutor(Executors.newSingleThreadExecutor());
        server.start();
    }

    /** 实际监听的端口。传 0 启动时用它可以拿到系统分配的端口。 */
    public int port() {
        return server.getAddress().getPort();
    }

    public void stop() {
        if (server != null) {
            server.stop(0);
        }
    }

    private void route(HttpExchange exchange) throws IOException {
        try {
            String path = exchange.getRequestURI().getPath();
            String method = exchange.getRequestMethod();

            if (path.equals("/") || path.equals(INDEX)) {
                serveIndex(exchange);
                return;
            }
            if (path.equals("/api/command") && method.equals("POST")) {
                handleCommand(exchange);
                return;
            }
            if (path.equals("/api/reset") && method.equals("POST")) {
                session.reset();
                send(exchange, 200, "text/plain; charset=UTF-8", "世界已重置");
                return;
            }
            send(exchange, 404, "text/plain; charset=UTF-8", "没有这个地址: " + path);
        } catch (RuntimeException ex) {
            send(exchange, 500, "text/plain; charset=UTF-8", "服务器错误: " + ex.getMessage());
        } finally {
            exchange.close();
        }
    }

    private void serveIndex(HttpExchange exchange) throws IOException {
        try (InputStream in = WebServer.class.getResourceAsStream(INDEX)) {
            if (in == null) {
                send(exchange, 500, "text/plain; charset=UTF-8", "缺少资源 " + INDEX);
                return;
            }
            String html = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            send(exchange, 200, "text/html; charset=UTF-8", html);
        }
    }

    private void handleCommand(HttpExchange exchange) throws IOException {
        String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        List<String> lines = session.execute(body);
        send(exchange, 200, "text/plain; charset=UTF-8", String.join("\n", lines));
    }

    private static void send(HttpExchange exchange, int status, String contentType, String body)
            throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", contentType);
        if (bytes.length == 0) {
            exchange.sendResponseHeaders(status, -1);
            return;
        }
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }
}
