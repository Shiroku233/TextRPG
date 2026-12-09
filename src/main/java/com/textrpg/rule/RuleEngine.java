package com.textrpg.rule;

import com.textrpg.capability.CapabilitySet;
import com.textrpg.component.Change;
import com.textrpg.component.Effect;
import com.textrpg.component.Intent;
import com.textrpg.engine.*;
import com.textrpg.expr.EvalContext;
import com.textrpg.expr.ExprEvaluator;
import com.textrpg.game.World;
import com.textrpg.content.EffectSpec;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 管线编排：动作过滤 → 能力快照 → 条件求值 → 效果展开 → 变更。
 * <p>
 * 规则现在来自数据（RuleLoader），这里只负责跑。
 */
public class RuleEngine {

    private final List<Rule> rules;
    private final Random random;

    private final CapabilityModifier capModifier = new CapabilityModifier();
    private final ExprEvaluator evaluator = new ExprEvaluator();
    private final Inspector inspector = new Inspector(evaluator);
    private final Expander expander = new Expander(evaluator);
    private final Resolver resolver = new Resolver();

    public RuleEngine(List<Rule> rules) {
        this(rules, new Random());
    }

    /** 固定种子，供测试与回放使用。 */
    public RuleEngine(List<Rule> rules, long seed) {
        this(rules, new Random(seed));
    }

    private RuleEngine(List<Rule> rules, Random random) {
        this.rules = rules;
        this.random = random;
    }

    public HandleResult handle(World world, Intent intent) {
        // 0. 动作过滤
        List<Rule> candidates = rules.stream()
                .filter(r -> r.action().equals(intent.action()))
                .toList();
        if (candidates.isEmpty()) {
            return HandleResult.unknownAction(intent.action());
        }

        // 1. 能力快照（按实体区分）
        CapabilitySet caps = capModifier.modify(intent);

        // 2. 条件求值
        EvalContext ctx = new EvalContext(world, intent, caps, random);
        List<Rule> passed = inspector.inspect(ctx, candidates);
        if (passed.isEmpty()) {
            return HandleResult.noCondition();
        }

        // 3. 效果展开 → 变更
        List<Change> changes = new ArrayList<>();
        for (Rule rule : passed)
        {
            for (EffectSpec spec : rule.effects()) {
                Effect effect = expander.expand(spec, ctx);
                Change change = resolver.resolve(rule,effect);
                changes.add(change);
            }
        }

        return HandleResult.ok(changes);
    }
}
