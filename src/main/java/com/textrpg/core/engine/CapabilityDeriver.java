package com.textrpg.core.engine;

import com.textrpg.core.model.capability.CapList;
import com.textrpg.core.model.capability.Capability;
import com.textrpg.core.model.capability.CapabilityDef;
import com.textrpg.core.model.capability.CapabilitySet;
import com.textrpg.core.component.Entity;
import com.textrpg.core.component.Intent;
import com.textrpg.core.expr.EvalContext;
import com.textrpg.core.expr.Expr;
import com.textrpg.core.expr.ExprEvaluator;
import com.textrpg.core.model.world.World;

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

    /**
     * 只推导一个实体（不管 intent）。
     * <p>
     * 给 {@code nearbyCap(e, cap, radius)} 用：规则要问"旁边的东西有没有某种能力"，
     * 而旁边的实体不在 intent 里。
     */
    public CapabilitySet derive(World world, Entity entity) {
        CapabilitySet set = new CapabilitySet();
        deriveInto(set, world, new Intent(entity, null, "", null), entity);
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
            for (Map.Entry<String, Expr> entry : def.params().entrySet()) {
                params.put(entry.getKey(), evaluator.eval(entry.getValue(), ctx));
            }
            caps.put(Capability.of(def.key(), params));
        }

        set.put(entity, caps);
    }
}
