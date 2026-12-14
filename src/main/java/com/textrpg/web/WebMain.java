package com.textrpg.web;

import com.textrpg.app.BuildInfo;
import com.textrpg.app.SaveService;
import com.textrpg.app.Session;

import java.awt.Desktop;
import java.net.BindException;
import java.net.URI;

/**
 * Web 壳的启动入口。
 * <p>
 * 控制台的 {@code Main} 保留不动，两个入口共用同一个 {@link Session} 实现，
 * 所以命令行为完全一致。
 * <p>
 * 启动：{@code java com.textrpg.web.WebMain [端口]}，默认 8080。
 * 传 {@code 0} 让系统自动分配一个空闲端口（启动后会打印实际端口）。
 * <p>
 * 单线程执行器是非守护线程，因此 main 返回后进程会继续运行。
 */
public final class WebMain {

    private static final int DEFAULT_PORT = 8080;

    private WebMain() {}

    public static void main(String[] args) throws Exception {
        boolean explicitPort = args.length > 0;
        int port = explicitPort ? Integer.parseInt(args[0]) : DEFAULT_PORT;

        WebServer server = new WebServer(new Session(true));
        try {
            server.start(port);
        } catch (BindException ex) {
            if (!explicitPort) {
                // 双击启动时不要因为 8080 被占用就退出：换一个系统分配的空闲端口
                System.out.println("端口 " + port + " 已被占用，自动换一个空闲端口。");
                server.start(0);
            } else {
                System.err.println("端口 " + port + " 已被占用。");
                System.err.println("换一个端口启动：java -jar TextRPG-" + BuildInfo.VERSION + ".jar 8081");
                System.err.println("或者传 0 让系统自动分配一个空闲端口。");
                System.exit(1);
                return;
            }
        }

        String url = "http://localhost:" + server.port();
        System.out.println("TextRPG " + BuildInfo.VERSION + " web: " + url);
        System.out.println("存档: " + SaveService.defaultPath());
        System.out.println("Ctrl+C 停止");
        openBrowser(url);
    }

    /** 双击启动时自动打开浏览器；加 -Dtextrpg.noBrowser=true 或 TEXTRPG_NO_BROWSER=1 可关闭。 */
    private static void openBrowser(String url) {
        if (Boolean.getBoolean("textrpg.noBrowser")
                || "1".equals(System.getenv("TEXTRPG_NO_BROWSER"))) {
            return;
        }
        try {
            if (!Desktop.isDesktopSupported()) return;
            Desktop desktop = Desktop.getDesktop();
            if (!desktop.isSupported(Desktop.Action.BROWSE)) return;
            desktop.browse(URI.create(url));
        } catch (Exception ignored) {
            // 无桌面环境/没有浏览器：不影响服务本身，控制台里有地址
        }
    }
}
