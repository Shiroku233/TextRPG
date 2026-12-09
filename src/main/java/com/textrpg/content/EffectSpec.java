package com.textrpg.content;

import com.textrpg.expr.Expr;

import java.util.Map;

/**
 * 一条效果的<b>模板</b>：op 加一组待求值的参数。
 * <p>
 * 为什么不直接用 {@link com.textrpg.component.Effect}：
 * Effect 是运行时实例，参数里装的是真实实体和算好的数值；
 * EffectSpec 是文件里的样子，参数里装的是表达式（如 {@code "$target"}）。
 * 两者的形状不同，中间必须有这一层。
 */
public record EffectSpec(String op, Map<String, Expr> params) {

    public EffectSpec {
        params = Map.copyOf(params);
    }
}
