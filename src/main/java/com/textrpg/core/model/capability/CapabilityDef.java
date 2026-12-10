package com.textrpg.core.model.capability;

import com.textrpg.core.expr.Expr;

import java.util.Map;

/**
 * 一条能力定义：满足 {@code when} 就获得这个能力，参数由 {@code params} 算出。
 * <p>
 * 与 {@link Capability} 的区别：CapabilityDef 是文件里的定义（全局一份），
 * Capability 是某个实体在某一刻推导出来的结果（可带具体数值）。
 */
public record CapabilityDef(String key, Expr when, Map<String, Expr> params) {

    public CapabilityDef {
        params = Map.copyOf(params);
    }
}
