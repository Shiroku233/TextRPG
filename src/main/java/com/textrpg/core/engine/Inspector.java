package com.textrpg.core.engine;

import com.textrpg.core.expr.EvalContext;
import com.textrpg.core.expr.ExprEvaluator;
import com.textrpg.core.model.rule.Rule;

import java.util.ArrayList;
import java.util.List;

/**
 * 对候选规则逐条求值它的条件表达式。
 * <p>
 * 条件不再返回 lambda 的 true/false，而是对 {@code when} 字符串求值。
 * 求值结果必须是布尔，否则报错（而不是静默当成 false）。
 */
public class Inspector {

    private final ExprEvaluator evaluator;

    public Inspector(ExprEvaluator evaluator) {
        this.evaluator = evaluator;
    }

    public List<Rule> inspect(EvalContext ctx, List<Rule> candidates) {
        List<Rule> passed = new ArrayList<>();
        for (Rule rule : candidates) {
            if (evaluator.evalBool(rule.condition(), ctx)) {
                passed.add(rule);
            }
        }
        return passed;
    }
}
