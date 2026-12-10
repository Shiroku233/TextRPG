package com.textrpg.core.content.base;

/**
 * 内容文件有问题时抛出。
 * <p>
 * 它表示的是"预期中的错误"（内容是人手写的，一定会错），而不是"程序出 bug 了"。
 * 这两类必须分开：前者该修 YAML，后者该修代码。
 * <p>
 * 消息格式为 {@code 资源名[:行号] — 原因}。内容文件会长到几百行，
 * 没有定位信息的报错等于没有报错。
 */
public class ContentException extends RuntimeException {

    public ContentException(String resource, int line, String reason) {
        super(format(resource, line, reason));
    }

    public ContentException(String resource, int line, String reason, Throwable cause) {
        super(format(resource, line, reason), cause);
    }

    private static String format(String resource, int line, String reason) {
        String where = (line > 0) ? resource + ":" + line : resource;
        return where + " — " + reason;
    }
}
