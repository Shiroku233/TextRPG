package com.textrpg;

import com.textrpg.core.component.Intent;
import com.textrpg.core.engine.Applicator;
import com.textrpg.core.engine.HandleResult;
import com.textrpg.core.engine.RuleEngine;
import com.textrpg.core.component.Entity;
import com.textrpg.core.model.world.World;
import com.textrpg.core.model.rule.RuleLoader;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 增量修改（ATTR_ADD）的契约测试。
 * <p>
 * 核心用例是"叠加"：两条各减一点伤害的规则必须都生效。
 * 用绝对值 SET 时它们会互相覆盖（实测得到 8 而不是 2）—— 这就是第 4 批修的缺口。
 */
class AttrAddTest {

    private static World worldWithGoblin() {
        World world = new World();
        Entity player = world.createEntity("玩家", "player");
        player.setAttr("strength", 6);
        Entity goblin = world.createEntity("哥布林", "goblin");
        goblin.setAttr("hp", 10);
        goblin.setAttr("tag", "非数值");   // 供 badtype 场景使用
        return world;
    }

    private static Entity goblin(World world) {
        return world.findByPrototype("goblin").get(0);
    }

    private static HandleResult act(World world, String action) {
        Entity player = world.findByPrototype("player").get(0);
        RuleEngine engine = new RuleEngine(RuleLoader.load("/rules/stacking.yaml"),
                com.textrpg.core.content.load.TemplateLoader.load().capabilities());
        HandleResult result = engine.handle(world, new Intent(player, null, action, goblin(world)));
        new Applicator(world).apply(result.changes());
        return result;
    }

    @Test
    void stackingRulesAddUpInsteadOfOverwriting() {
        World world = worldWithGoblin();
        act(world, "stack");

        assertEquals(2.0, goblin(world).attr("hp", 0.0), 1e-9,
                "10 - 6 - 2 = 2：两条并列规则必须都生效");
    }

    @Test
    void addCreatesMissingAttribute() {
        World world = worldWithGoblin();
        act(world, "create");

        assertTrue(goblin(world).hasAttr("poison"), "缺失属性应按 0 处理并创建");
        assertEquals(3.0, goblin(world).attr("poison", 0.0), 1e-9);
    }

    @Test
    void addToNonNumericAttributeIsRejected() {
        World world = worldWithGoblin();

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> act(world, "badtype"));

        assertTrue(ex.getMessage().contains("tag"), ex.getMessage());
        assertEquals("非数值", goblin(world).attr("tag"), "失败后属性不应被改动");
    }

    @Test
    void negativeValuesAreNotClamped() {
        World world = worldWithGoblin();
        act(world, "neg");

        assertEquals(-10.0, goblin(world).attr("hp", 0.0), 1e-9,
                "当前没有死亡规则，所以不减到 0 为止");
    }

    @Test
    void mixedSetAndAddDependsOnOrder() {
        World world = worldWithGoblin();
        act(world, "mixed");

        // 夹具里 SET 在前、ADD 在后：hp = 5，然后 5 + (-2) = 3。
        // 这是已知的顺序相关性（规范 §14.8），不是本批要修的问题。
        assertEquals(3.0, goblin(world).attr("hp", 0.0), 1e-9);
    }
}
