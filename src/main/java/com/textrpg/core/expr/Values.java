package com.textrpg.core.expr;

import com.textrpg.core.component.Entity;

import java.util.Objects;

/**
 * 求值器与内建函数共用的类型转换规则。
 * <p>
 * 单列出来是因为"什么算数值、怎么比较、报错怎么描述"必须只有一套，
 * 否则同样一个类型错误，内置函数和运算符会给出两种说法。
 */
final class Values {

    private Values() {}

    static String typeName(Object v) {
        if (v == null) return "null";
        if (v instanceof Number) return "数值";
        if (v instanceof Boolean) return "布尔";
        if (v instanceof String) return "字符串";
        if (v instanceof Entity) return "实体";
        return v.getClass().getSimpleName();
    }

    static double num(Object v, String where) {
        if (v instanceof Number n) return n.doubleValue();
        throw new ExprException(where + " 期望数值，实际是 " + typeName(v), 0);
    }

    static boolean bool(Object v, String where) {
        if (v instanceof Boolean b) return b;
        throw new ExprException(where + " 期望布尔值，实际是 " + typeName(v), 0);
    }

    static String str(Object v, String where) {
        if (v instanceof String s) return s;
        throw new ExprException(where + " 期望字符串，实际是 " + typeName(v), 0);
    }

    static Entity entity(Object v, String where) {
        if (v == null) return null;
        if (v instanceof Entity e) return e;
        throw new ExprException(where + " 期望实体，实际是 " + typeName(v), 0);
    }

    /** 数值按数值比较，其余按对象相等。null 与 null 相等。 */
    static boolean equal(Object l, Object r) {
        if (l instanceof Number a && r instanceof Number b) {
            return a.doubleValue() == b.doubleValue();
        }
        return Objects.equals(l, r);
    }
}
