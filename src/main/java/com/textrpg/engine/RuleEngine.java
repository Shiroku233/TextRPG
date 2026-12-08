package com.textrpg.engine;


import com.textrpg.capability.CapList;
import com.textrpg.component.Change;
import com.textrpg.component.Effect;
import com.textrpg.component.Intent;
import com.textrpg.game.World;
import com.textrpg.rule.Rule;

import java.util.ArrayList;
import java.util.List;

public class RuleEngine {
    private final List<Rule> rules;
    private final CapabilityModifier capModifier = new CapabilityModifier();
    private final Inspector inspector = new Inspector();
    private final Resolver resolver = new Resolver();

    public RuleEngine(List<Rule> rules) { this.rules = rules; }

    public HandleResult handle(World world, Intent intent) {
        // 0. 语法校验
        List<Rule> candidates = rules.stream()
                .filter(r -> r.action.equals(intent.action()))
                .toList();
        if (candidates.isEmpty()) {
            return HandleResult.unknownAction(intent.action());
        }

        // 1. 能力快照
        CapList caps = capModifier.modify(intent);

        // 2. 打包 ctx + Inspector
        Rule.Ctx ctx = new Rule.Ctx(world, intent, caps);
        List<Rule> passed = inspector.inspect(ctx, candidates);
        if (passed.isEmpty()) {
            return HandleResult.noCondition();
        }

        // 3. produce → resolution
        List<Change> changes = new ArrayList<>();
        for (Rule r : passed) {
            Effect e = r.effectMaker.apply(ctx);
            changes.add(resolver.resolve(r, e));
        }

        // 4. 返回
        return HandleResult.ok(changes);
    }
}
