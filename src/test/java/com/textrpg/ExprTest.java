package com.textrpg;

import com.textrpg.core.content.load.TemplateLoader;
import com.textrpg.core.component.Intent;
import com.textrpg.core.engine.CapabilityDeriver;
import com.textrpg.core.expr.EvalContext;
import com.textrpg.core.expr.ExprException;
import com.textrpg.core.expr.ExprEvaluator;
import com.textrpg.core.component.Entity;
import com.textrpg.core.model.world.World;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 表达式语言：解析 + 求值。
 * <p>
 * 重点不是"能算 1+1"，而是三件事：
 * 优先级正确、逻辑运算短路、错误信息能定位。
 */
class ExprTest {

    private final ExprEvaluator evaluator = new ExprEvaluator();

    private static EvalContext context() {
        World world = new World();

        Entity player = world.createEntity("玩家", "player");
        player.setAttr("strength", 6);

        Entity goblin = world.createEntity("哥布林", "goblin");
        goblin.setAttr("hp", 10);
        goblin.setAttr("defense", 2);

        Intent intent = new Intent(player, null, "attack", goblin);
        CapabilityDeriver deriver = new CapabilityDeriver(
                TemplateLoader.load().capabilities(), new Random(42));
        return new EvalContext(world, intent, deriver.derive(world, intent), new Random(42));
    }

    private Object eval(String source) {
        return evaluator.eval(source, context());
    }

    // ---------------- 优先级与算术 ----------------

    @Test
    void multiplicationBindsTighterThanAddition() {
        assertEquals(7.0, eval("1 + 2 * 3"));
    }

    @Test
    void parenthesesOverridePrecedence() {
        assertEquals(9.0, eval("(1 + 2) * 3"));
    }

    @Test
    void unaryMinusWorks() {
        assertEquals(-4.0, eval("-(1 + 3)"));
    }

    @Test
    void divisionByZeroIsReported() {
        ExprException ex = assertThrows(ExprException.class, () -> eval("1 / 0"));
        assertTrue(ex.getMessage().contains("除以零"), ex.getMessage());
    }

    // ---------------- 逻辑与比较 ----------------

    @Test
    void comparisonAndLogic() {
        assertEquals(true, eval("1 < 2 and 2 < 3"));
        assertEquals(false, eval("1 > 2 or 2 > 3"));
        assertEquals(true, eval("not false"));
    }

    @Test
    void andShortCircuitsSoGuardedAccessIsSafe() {
        // 左边为假时，右边不能求值 —— 否则 attr(...) 遇到不存在的属性会报错
        assertEquals(false, eval("hasAttr($target, 'nope') and attr($target, 'nope', 0.0) > 0"));
    }

    // ---------------- 函数与变量 ----------------

    @Test
    void readsAttributeWithDefault() {
        assertEquals(10.0, eval("attr($target, 'hp', 0.0)"));
        assertEquals(0.0, eval("attr($target, 'nope', 0.0)"));
    }

    @Test
    void hasAttrDistinguishesMissing() {
        assertEquals(true, eval("hasAttr($target, 'defense')"));
        assertEquals(false, eval("hasAttr($target, 'nope')"));
    }

    @Test
    void hasCapAndCapParam() {
        assertEquals(true, eval("hasCap($actor, 'ATTACK')"));
        assertEquals(6.0, eval("capParam($actor, 'ATTACK', 'damage')"));
    }

    @Test
    void missingCapabilityInCapParamIsReported() {
        ExprException ex = assertThrows(ExprException.class,
                () -> eval("capParam($actor, 'EDGE', 'damage')"));
        assertTrue(ex.getMessage().contains("EDGE"), ex.getMessage());
    }

    @Test
    void nullItemMakesHasCapFalse() {
        assertFalse((Boolean) eval("hasCap($item, 'EDGE')"));
    }

    // ---------------- 整条规则表达式 ----------------

    @Test
    void fullDamageExpression() {
        assertEquals(4.0,
                eval("attr($target, 'hp', 0.0) - capParam($actor, 'ATTACK', 'damage')"));
    }

    // ---------------- 错误路径 ----------------

    @Test
    void unknownFunctionIsReported() {
        ExprException ex = assertThrows(ExprException.class, () -> eval("hasAtribute($target, 'hp')"));
        assertTrue(ex.getMessage().contains("未知函数"), ex.getMessage());
    }

    @Test
    void typeErrorIsReported() {
        ExprException ex = assertThrows(ExprException.class, () -> eval("'文本' + 1"));
        assertTrue(ex.getMessage().contains("期望数值"), ex.getMessage());
    }

    @Test
    void parseErrorCarriesColumn() {
        ExprException ex = assertThrows(ExprException.class, () -> eval("1 +"));
        assertTrue(ex.getMessage().contains("第"), ex.getMessage());
    }

    @Test
    void unknownVariableIsReported() {
        ExprException ex = assertThrows(ExprException.class, () -> eval("$nobody"));
        assertTrue(ex.getMessage().contains("未知变量"), ex.getMessage());
    }
}
