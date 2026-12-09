package com.textrpg.rule;

import com.textrpg.capability.CapabilityLoader;
import com.textrpg.capability.CapabilitySet;
import com.textrpg.component.Change;
import com.textrpg.component.Effect;
import com.textrpg.component.Intent;
import com.textrpg.content.EffectSpec;
import com.textrpg.engine.CapabilityDeriver;
import com.textrpg.engine.Expander;
import com.textrpg.engine.HandleResult;
import com.textrpg.engine.Inspector;
import com.textrpg.engine.Resolver;
import com.textrpg.expr.EvalContext;
import com.textrpg.expr.ExprEvaluator;
import com.textrpg.game.World;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 管线编排：动作过滤 → 能力推导 → 条件求值 → 效果展开 → 变更。
 * <p>
 * 规则来自 {@code rules/*.yaml}，能力来自 {@code capabilities/*.yaml}，
 * 两者都是数据；这里只负责跑。
 */
public class RuleEngine {

    private static final String CAPABILITIES_RESOURCE = "/capabilities/core.yaml";

    private final List<Rule> rules;
    private final Random random;
    private final CapabilityDeriver capabilityDeriver;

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
        // 能力表很小，随引擎加载；将来若支持内容包，再改成注入。
        this.capabilityDeriver = new CapabilityDeriver(
                CapabilityLoader.load(CAPABILITIES_RESOURCE), random);
    }

    public HandleResult handle(World world, Intent intent) {
        // 0. 动作过滤
        List<Rule> candidates = rules.stream()
                .filter(r -> r.action().equals(intent.action()))
                .toList();
        if (candidates.isEmpty()) {
            return HandleResult.unknownAction(intent.action());
        }

        // 1. 能力推导（数据驱动，按实体分开）
        CapabilitySet caps = capabilityDeriver.derive(world, intent);

        // 2. 条件求值
        EvalContext ctx = new EvalContext(world, intent, caps, random);
        List<Rule> passed = inspector.inspect(ctx, candidates);
        if (passed.isEmpty()) {
            return HandleResult.noCondition();
        }

        // 3. 效果展开 → 变更
        List<Change> changes = new ArrayList<>();
        for (Rule rule : passed) {
            for (EffectSpec spec : rule.effects()) {
                Effect effect = expander.expand(spec, ctx);
                changes.add(resolver.resolve(rule, effect));
            }
        }

        return HandleResult.ok(changes);
    }
}
