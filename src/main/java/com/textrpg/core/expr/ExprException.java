package com.textrpg.core.expr;

/**
 * 表达式解析或求值失败。
 * <p>
 * 带列号，因为规则文件里的表达式是一整行字符串：
 * 没有定位信息的报错，作者只能盯着整行猜。
 */
public class ExprException extends RuntimeException {

    private final int position;

    public ExprException(String message, int position) {
        super(format(message, position));
        this.position = position;
    }

    public ExprException(String message, int position, Throwable cause) {
        super(format(message, position), cause);
        this.position = position;
    }

    /** 1 起算的列号；0 表示未知。 */
    public int position() {
        return position;
    }

    private static String format(String message, int position) {
        return position > 0 ? message + "（第 " + position + " 列）" : message;
    }
}
