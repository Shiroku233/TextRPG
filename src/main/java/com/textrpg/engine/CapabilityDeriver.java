package com.textrpg.engine;

import com.textrpg.capability.CapList;
import com.textrpg.capability.Capability;
import com.textrpg.capability.CapabilityDef;
import com.textrpg.capability.CapabilitySet;
import com.textrpg.component.Entity;
import com.textrpg.component.Intent;
import com.textrpg.expr.EvalContext;
import com.textrpg.expr.ExprEvaluator;
import com.textrpg.game.World;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * 从能力定义表推导每个参与实体的能力。
 * <p>
 * 取代了原来硬编码的 {@code CapabilityModifier}：那时只认 strength→ATTACK、
 * sharpness→EDGE，每加一种能力都要改 Java。现在能力定义是数据（capabilities/*.yaml）。
 * <p>
 * 推导范围是 intent 涉及的三个实体：actor、item、target。
 * 三者都要推导，否则规则里的 {@code hasCap($target, 'IGNITABLE')} 永远为假。
 */
public final class CapabilityDeriver {

    private final List<CapabilityDef> defs;
    private final Random random;
    private final ExprEvaluator evaluator = new ExprEvaluator();

    public CapabilityDeriver(List<CapabilityDef> defs, Random random) {
        this.defs = List.copyOf(defs);
        this.random = random;
    }

    public CapabilitySet derive(World world, Intent intent) {
        CapabilitySet set = new CapabilitySet();
        deriveInto(set, world, intent, intent.actor());
        deriveInto(set, world, intent, intent.item());
        deriveInto(set, world, intent, intent.target());
        return set;
    }

    private void deriveInto(CapabilitySet set, World world, Intent intent, Entity entity) {
        if (entity == null) {
            return;
        }

        CapList caps = new CapList();
        // 推导期能力表为空：能力条件读不到其它能力，避免"谁先算"的循环依赖。
        EvalContext ctx = new EvalContext(world, intent, new CapabilitySet(), random, entity);

        for (CapabilityDef def : defs) {
            if (!evaluator.evalBool(def.when(), ctx)) {
                continue;
            }
            Map<String, Object> params = new LinkedHashMap<>();
            for (Map.Entry<String, com.textrpg.expr.Expr> entry : def.params().entrySet()) {
                params.put(entry.getKey(), evaluator.eval(entry.getValue(), ctx));
            }
            caps.put(Capability.of(def.key(), params));
        }

        set.put(entity, caps);
    }
}
