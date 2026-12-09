package com.textrpg.rule;

import com.textrpg.content.EffectSpec;
import com.textrpg.expr.Expr;

import java.util.List;

/**
 * 一条法则：动作 + 条件 + 效果模板。
 * <p>
 * 与改造前的区别：{@code Predicate<Ctx>} / {@code Function<Ctx, Effect>} 两个 lambda
 * 被换成了 {@link Expr} 与 {@link EffectSpec}。这不是"保留旧代码加新东西"——
 * lambda 已经不存在了，规则从此可以以数据形式存在。
 */
public record Rule(String id, String action, Expr condition, List<EffectSpec> effects) {

    public Rule {
        effects = List.copyOf(effects);
    }
}
