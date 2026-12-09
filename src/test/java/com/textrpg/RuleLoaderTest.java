package com.textrpg;

import com.textrpg.content.ContentException;
import com.textrpg.content.EffectSpec;
import com.textrpg.rule.Rule;
import com.textrpg.rule.RuleLoader;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 规则加载器：YAML → Rule 的转换契约。
 */
class RuleLoaderTest {

    @Test
    void loadsRulesFromYaml() {
        List<Rule> rules = RuleLoader.load("/rules/combat.yaml");

        // 按 id 找，不写死数量 —— 规则表会持续增长，数量断言只会变成维护负担。
        Rule base = rules.stream()
                .filter(r -> r.id().equals("combat.strike.base"))
                .findFirst()
                .orElseThrow(() -> new AssertionError("缺少 combat.strike.base"));

        assertEquals("attack", base.action());
        assertEquals(1, base.effects().size());
    }

    @Test
    void effectSpecKeepsOpAndParams() {
        EffectSpec spec = RuleLoader.load("/rules/combat.yaml").get(0).effects().get(0);

        assertEquals("ATTR_ADD", spec.op(), "第 4 批起战斗规则改用增量");
        assertTrue(spec.params().containsKey("target"), spec.params().keySet().toString());
        assertTrue(spec.params().containsKey("key"), spec.params().keySet().toString());
        assertTrue(spec.params().containsKey("value"), spec.params().keySet().toString());
    }

    @Test
    void missingRuleResourceFailsLoudly() {
        ContentException ex = assertThrows(ContentException.class,
                () -> RuleLoader.load("/rules/nope.yaml"));

        assertTrue(ex.getMessage().contains("资源不存在"), ex.getMessage());
    }

    @Test
    void brokenExpressionReportsRuleId() {
        ContentException ex = assertThrows(ContentException.class,
                () -> RuleLoader.load("/rules/broken.yaml"));

        assertTrue(ex.getMessage().contains("broken.rule"), ex.getMessage());
    }

    @Test
    void unknownOpFailsAtLoadTime() {
        ContentException ex = assertThrows(ContentException.class,
                () -> RuleLoader.load("/rules/bad-op.yaml"));

        assertTrue(ex.getMessage().contains("未知 op"), ex.getMessage());
    }

    @Test
    void missingRequiredParamFailsAtLoadTime() {
        ContentException ex = assertThrows(ContentException.class,
                () -> RuleLoader.load("/rules/missing-param.yaml"));

        assertTrue(ex.getMessage().contains("缺少参数 key"), ex.getMessage());
    }

    @Test
    void missingCreatePrototypeFailsAtLoadTime() {
        ContentException ex = assertThrows(ContentException.class,
                () -> RuleLoader.load("/rules/missing-create-param.yaml"));

        assertTrue(ex.getMessage().contains("缺少参数 prototype"), ex.getMessage());
    }
}
