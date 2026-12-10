package com.textrpg;

import com.textrpg.core.component.Intent;
import com.textrpg.core.content.load.TemplateLoader;
import com.textrpg.core.engine.CapabilityDeriver;
import com.textrpg.core.expr.EvalContext;
import com.textrpg.core.expr.ExprEvaluator;
import com.textrpg.core.component.Entity;
import com.textrpg.core.model.world.World;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 规则语言规范（docs/09-规则语言规范.md）的一致性测试。
 * <p>
 * 这份测试的作用不是"发现 bug"，而是<b>锁住规范</b>：
 * 以后有人改语言实现，必须让这些断言继续成立，否则就是破坏性变更。
 * 每条测试的注释都指回规范的具体章节。
 */
class SpecConformanceTest {

    private final ExprEvaluator evaluator = new ExprEvaluator();

    private static EvalContext context() {
        World world = new World();
        Entity player = world.createEntity("玩家", "player");
        player.setAttr("strength", 6);
        Entity goblin = world.createEntity("哥布林", "goblin");
        goblin.setAttr("hp", 10);

        Intent intent = new Intent(player, null, "attack", goblin);
        CapabilityDeriver deriver = new CapabilityDeriver(
                TemplateLoader.load().capabilities(), new Random(1));
        return new EvalContext(world, intent, deriver.derive(world, intent), new Random(1));
    }

    private Object eval(String source) {
        return evaluator.eval(source, context());
    }

    // §5 词法 / §6 文法

    @Test
    void nullLiteral() {
        assertEquals(null, eval("null"));
    }

    @Test
    void symbolicOperatorsAreEquivalentToWordForms() {
        assertEquals(Boolean.TRUE, eval("!false"));
        assertEquals(Boolean.TRUE, eval("true || false"));
        assertEquals(Boolean.FALSE, eval("true && false"));
    }

    @Test
    void moduloOperator() {
        assertEquals(1.0, eval("5 % 2"));
    }

    @Test
    void stringEscapes() {
        assertEquals("it's", eval("'it\\'s'"));
    }

    // §6.2 优先级

    @Test
    void unaryMinusBindsTighterThanMultiplication() {
        assertEquals(-6.0, eval("- 2 * 3"));
    }

    @Test
    void notBindsToTheImmediateOperandOnly() {
        assertEquals(Boolean.FALSE, eval("not true and false"));
    }

    // §7 类型系统

    @Test
    void numericEqualityCrossesIntegerAndDouble() {
        assertEquals(Boolean.TRUE, eval("1 == 1.0"));
    }

    @Test
    void stringAndNumberAreNeverEqual() {
        assertEquals(Boolean.FALSE, eval("'1' == 1"));
    }

    // §9.1 / §9.2 null 实体的兜底

    @Test
    void attrOnNullEntityReturnsDefault() {
        assertEquals(7.0, eval("attr($item, 'x', 7.0)"));
    }

    @Test
    void hasAttrOnNullEntityIsFalse() {
        assertEquals(Boolean.FALSE, eval("hasAttr($item, 'x')"));
    }

    @Test
    void hasCapOnNullEntityIsFalse() {
        assertEquals(Boolean.FALSE, eval("hasCap($item, 'EDGE')"));
    }

    // §9.1 数值函数

    @Test
    void numericHelpers() {
        assertEquals(3.0, eval("clamp(5, 0, 3)"));
        assertEquals(2.0, eval("min(2, 3)"));
        assertEquals(3.0, eval("max(2, 3)"));
    }

    @Test
    void rollIsInUnitInterval() {
        double r = (Double) eval("roll()");
        assertTrue(r >= 0 && r < 1, "roll() 应在 [0,1)，实际 " + r);
    }
}
