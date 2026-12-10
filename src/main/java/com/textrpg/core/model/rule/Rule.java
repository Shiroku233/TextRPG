package com.textrpg.core.model.rule;

import com.textrpg.core.expr.Expr;

import java.util.List;
import java.util.Map;

/**
 * 一条法则：动作 + 条件 + 效果模板。
 * <p>
 * lambda 已经不存在了：条件与效果都以数据形式存在，规则可以完全从 YAML 加载。
 */
public record Rule(String id, String action, Expr condition, List<EffectSpec> effects) {

    public Rule {
        effects = List.copyOf(effects);
    }

    /**
     * 未求值的效果模板：op + 参数表达式。
     * <p>
     * 只属于规则，不能脱离 {@link Rule} 存在，所以做成嵌套 record。
     * 求值后得到 {@link EffectOp}（参数已是具体值），再交给 Resolver。
     */
    public record EffectSpec(String op, Map<String, Expr> params) {

        public EffectSpec {
            params = Map.copyOf(params);
        }
    }
}
