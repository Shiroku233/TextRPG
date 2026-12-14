package com.textrpg.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.textrpg.app.SaveException;
import com.textrpg.app.SaveService;
import com.textrpg.app.Session;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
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

    private static final String INDEX = "/web/index.html";

    /** 视窗接口用 JSON；命令接口仍是纯文本。 */
    private static final ObjectMapper JSON = new ObjectMapper();

    private final Session session;
    private final SaveService saves = new SaveService();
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

            if (path.equals("/") || path.equals("/index.html")) {
                serveResource(exchange, INDEX, "text/html; charset=UTF-8");
                return;
            }
            if (path.startsWith("/web/")) {
                serveResource(exchange, path, contentTypeOf(path));
                return;
            }
            if (path.equals("/api/command") && method.equals("POST")) {
                handleCommand(exchange);
                return;
            }
            if (path.equals("/api/view") && method.equals("GET")) {
                handleView(exchange);
                return;
            }
            if (path.equals("/api/cell") && method.equals("GET")) {
                handleCell(exchange);
                return;
            }
            if (path.equals("/api/reset") && method.equals("POST")) {
                handleReset(exchange);
                return;
            }
            if (path.equals("/api/save") && method.equals("POST")) {
                handleSave(exchange);
                return;
            }
            if (path.equals("/api/load") && method.equals("POST")) {
                handleLoad(exchange);
                return;
            }
            if (path.equals("/api/save-exists") && method.equals("GET")) {
                send(exchange, 200, "text/plain; charset=UTF-8",
                        saves.exists() ? "yes" : "no");
                return;
            }
            send(exchange, 404, "text/plain; charset=UTF-8", "没有这个地址: " + path);
        } catch (RuntimeException ex) {
            send(exchange, 500, "text/plain; charset=UTF-8", "服务器错误: " + ex.getMessage());
        } finally {
            exchange.close();
        }
    }

    /** 从 classpath 读静态资源。路径就是资源路径（如 {@code /web/app.js}）。 */
    private void serveResource(HttpExchange exchange, String resource, String contentType)
            throws IOException {
        try (InputStream in = WebServer.class.getResourceAsStream(resource)) {
            if (in == null) {
                send(exchange, 404, "text/plain; charset=UTF-8", "缺少资源 " + resource);
                return;
            }
            String body = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            send(exchange, 200, contentType, body);
        }
    }

    private static String contentTypeOf(String path) {
        if (path.endsWith(".css")) return "text/css; charset=UTF-8";
        if (path.endsWith(".js")) return "application/javascript; charset=UTF-8";
        if (path.endsWith(".html")) return "text/html; charset=UTF-8";
        return "text/plain; charset=UTF-8";
    }

    private void handleCommand(HttpExchange exchange) throws IOException {
        String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        List<String> lines = new ArrayList<>(session.execute(body));
        for (Session.GoalState goal : session.drainNewlyCompletedGoals()) {
            lines.add("[事件] 里程碑达成：" + goal.title());
        }

        // 自动存档：尽力而为，失败不打断游戏
        try {
            saves.save(session);
        } catch (RuntimeException ignored) {
            // 磁盘满/权限问题等：下一次手动保存再报
        }

        send(exchange, 200, "text/plain; charset=UTF-8", String.join("\n", lines));
    }

    private void handleSave(HttpExchange exchange) throws IOException {
        try {
            saves.save(session);
            send(exchange, 200, "text/plain; charset=UTF-8", "已保存");
        } catch (SaveException ex) {
            send(exchange, 400, "text/plain; charset=UTF-8", ex.getMessage());
        }
    }

    /** 重置：先备份旧档，再重置并立即保存新世界；备份失败则取消重置。 */
    private void handleReset(HttpExchange exchange) throws IOException {
        Path backup;
        try {
            backup = saves.backupForReset();
        } catch (SaveException ex) {
            send(exchange, 400, "text/plain; charset=UTF-8",
                    "重置已取消：" + ex.getMessage());
            return;
        }

        session.reset();

        try {
            saves.save(session);
        } catch (SaveException ex) {
            String tail = (backup == null) ? "" : "（旧存档备份：" + backup.getFileName() + "）";
            send(exchange, 400, "text/plain; charset=UTF-8",
                    "世界已重置，但新存档保存失败：" + ex.getMessage() + tail);
            return;
        }

        String message = (backup == null)
                ? "世界已重置，并已保存新进度"
                : "世界已重置，旧存档已备份为 " + backup.getFileName();
        send(exchange, 200, "text/plain; charset=UTF-8", message);
    }

    private void handleLoad(HttpExchange exchange) throws IOException {
        try {
            saves.load(session);
            send(exchange, 200, "text/plain; charset=UTF-8", "已读取存档");
        } catch (SaveException ex) {
            send(exchange, 400, "text/plain; charset=UTF-8", ex.getMessage());
        }
    }

    /** 视窗数据：所在格、可视范围、可交互实体、持有物、命令表。只读快照。 */
    private void handleView(HttpExchange exchange) throws IOException {
        writeJson(exchange, Viewport.build(
                session.world(), session.player(), session.commandDefs(),
                session.statuses(), session.symbols(), session.goalStates()));
    }

    /** 单格预览。查询串形如 {@code ?x=3&y=4}。 */
    private void handleCell(HttpExchange exchange) throws IOException {
        int[] xy = parseXY(exchange.getRequestURI().getQuery());
        if (xy == null) {
            send(exchange, 400, "text/plain; charset=UTF-8", "需要整数参数 x 与 y");
            return;
        }
        writeJson(exchange, Viewport.cell(
                session.world(), session.player(), xy[0], xy[1],
                session.statuses(), session.symbols()));
    }

    private static void writeJson(HttpExchange exchange, Object value) throws IOException {
        byte[] bytes = JSON.writeValueAsBytes(value);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
        exchange.sendResponseHeaders(200, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    /** 只认 {@code x=} 与 {@code y=}，两个都要有且能解析成整数。 */
    private static int[] parseXY(String query) {
        if (query == null) return null;

        Integer x = null;
        Integer y = null;
        for (String part : query.split("&")) {
            int eq = part.indexOf('=');
            if (eq < 0) continue;

            String key = part.substring(0, eq);
            String value = part.substring(eq + 1);
            try {
                if (key.equals("x")) x = Integer.parseInt(value);
                if (key.equals("y")) y = Integer.parseInt(value);
            } catch (NumberFormatException ex) {
                return null;
            }
        }
        return (x == null || y == null) ? null : new int[]{x, y};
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
