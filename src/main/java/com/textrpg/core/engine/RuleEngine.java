package com.textrpg.core.engine;

import com.textrpg.core.model.capability.CapabilityDef;
import com.textrpg.core.model.capability.CapabilitySet;
import com.textrpg.core.component.Change;
import com.textrpg.core.model.rule.EffectOp;
import com.textrpg.core.component.Intent;
import com.textrpg.core.expr.EvalContext;
import com.textrpg.core.expr.ExprEvaluator;
import com.textrpg.core.model.world.World;
import com.textrpg.core.model.rule.Rule;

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

    private final List<Rule> rules;
    private final List<CapabilityDef> capabilities;
    private final Random random;
    private final CapabilityDeriver capabilityDeriver;

    private final ExprEvaluator evaluator = new ExprEvaluator();
    private final Inspector inspector = new Inspector(evaluator);
    private final Expander expander = new Expander(evaluator);
    private final Resolver resolver = new Resolver();

    public RuleEngine(List<Rule> rules, List<CapabilityDef> capabilities) {
        this(rules, capabilities, new Random());
    }

    /** 固定种子，供测试与回放使用。 */
    public RuleEngine(List<Rule> rules, List<CapabilityDef> capabilities, long seed) {
        this(rules, capabilities, new Random(seed));
    }

    private RuleEngine(List<Rule> rules, List<CapabilityDef> capabilities, Random random) {
        this.rules = rules;
        this.capabilities = capabilities;
        this.random = random;
        // 能力表由 TemplateLoader 统一加载后注入；引擎不读文件。
        this.capabilityDeriver = new CapabilityDeriver(capabilities, random);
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
        EvalContext ctx = new EvalContext(world, intent, caps, random, null,
                entity -> capabilityDeriver.derive(world, entity));
        List<Rule> passed = inspector.inspect(ctx, candidates);
        if (passed.isEmpty()) {
            return HandleResult.noCondition();
        }

        // 3. 效果展开 → 变更
        List<Change> changes = new ArrayList<>();
        for (Rule rule : passed) {
            for (Rule.EffectSpec spec : rule.effects()) {
                EffectOp effect = expander.expand(spec, ctx);
                changes.add(resolver.resolve(rule, effect));
            }
            // 互斥分支：命中即停，后续规则不再参与（概率表不能各掷一次）
            if (rule.exclusive()) break;
        }

        return HandleResult.ok(changes);
    }
}
