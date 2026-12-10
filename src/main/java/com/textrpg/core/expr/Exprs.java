package com.textrpg.core.expr;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 把 YAML 里的值转成表达式节点。
 * <p>
 * 规则和能力的装载器都需要这套规则，所以集中在一处：
 * <ul>
 *   <li>以 {@code =} 开头的字符串 → 表达式</li>
 *   <li>其它字符串 → 字面量</li>
 *   <li>数字 → 字面量（统一 Double）</li>
 *   <li>嵌套 map → {@link Expr.Obj}，叶子递归处理</li>
 * </ul>
 */
public final class Exprs {

    private Exprs() {}

    public static Expr fromYaml(Object value) {
        if (value instanceof String s) {
            if (s.startsWith("=")) {
                return ExprParser.parse(s.substring(1).trim());
            }
            return new Expr.Lit(s);
        }
        if (value instanceof Number n) {
            return new Expr.Lit(n.doubleValue());
        }
        if (value instanceof Map<?, ?> map) {
            Map<String, Expr> entries = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                entries.put(String.valueOf(entry.getKey()), fromYaml(entry.getValue()));
            }
            return new Expr.Obj(entries);
        }
        return new Expr.Lit(value);
    }
}
