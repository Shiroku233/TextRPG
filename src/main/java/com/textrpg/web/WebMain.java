package com.textrpg.web;

import com.textrpg.game.Session;

import java.net.BindException;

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
        int port = (args.length > 0) ? Integer.parseInt(args[0]) : DEFAULT_PORT;

        WebServer server = new WebServer(new Session(true));
        try {
            server.start(port);
        } catch (BindException ex) {
            // 端口被占用是最常见的问题，给一条能照着做的提示，而不是把栈打给用户看。
            System.err.println("端口 " + port + " 已被占用。");
            System.err.println("两种处理：");
            System.err.println("  1) 在运行配置里加程序参数换端口，例如 8081");
            System.err.println("  2) 传 0 让系统自动分配，启动后会打印实际端口");
            System.exit(1);
            return;
        }

        System.out.println("TextRPG web: http://localhost:" + server.port());
        System.out.println("Ctrl+C 停止");
    }
}
