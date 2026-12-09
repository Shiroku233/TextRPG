package com.textrpg.engine;

import com.textrpg.component.Effect;
import com.textrpg.expr.EvalContext;
import com.textrpg.expr.ExprEvaluator;
import com.textrpg.content.EffectSpec;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 把效果<b>模板</b>展开成效果<b>实例</b>：逐个求值参数表达式。
 * <p>
 * 这一层是 Resolver 的上游：
 * <pre>
 *   EffectSpec{"MODIFY_ATTR", target=$target, value="..."}
 *        ↓ Expander（求值）
 *   Effect{"MODIFY_ATTR", target=实体, value=4.0}
 *        ↓ Resolver（翻译成变更）
 *   Change{"SET_ATTR", 目标, hp, 4.0}
 * </pre>
 */
public class Expander {

    private final ExprEvaluator evaluator;

    public Expander(ExprEvaluator evaluator) {
        this.evaluator = evaluator;
    }

    public Effect expand(EffectSpec spec, EvalContext ctx) {
        Map<String, Object> params = new LinkedHashMap<>();
        for (Map.Entry<String, com.textrpg.expr.Expr> entry : spec.params().entrySet()) {
            params.put(entry.getKey(), evaluator.eval(entry.getValue(), ctx));
        }
        return new Effect(spec.op(), params);
    }
}
