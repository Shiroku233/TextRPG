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
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 引擎冒烟测试：钉住当前行为，作为后续重构的回归基线。
 * <p>
 * 这里断言的是"现状"，不是"理想"。规则改动后如果它变红，先确认是不是有意为之。
 * 注意：规则现在来自 {@code /rules/combat.yaml}，所以这个测试同时验证了"数据驱动的规则能跑"。
 */
class EngineSmokeTest {

    @Test
    void numericNoiseIsRoundedForDisplay() {
        assertEquals("2.4",
                com.textrpg.core.engine.ChangeRenderer.format(2.4000000000000004));
        assertEquals("-0.4",
                com.textrpg.core.engine.ChangeRenderer.format(-0.40000000000000036));
        assertEquals("4",
                com.textrpg.core.engine.ChangeRenderer.format(4.0));
        assertEquals("0.08",
                com.textrpg.core.engine.ChangeRenderer.format(0.08));
    }

    private static World worldWithFighterAndGoblin() {
        World world = TestWorld.room();

        Entity player = world.createEntity("玩家", "player");
        player.setAttr("strength", 6);
        player.setAttr("hp", 20);
        TestWorld.place(world, player, 3, 4);

        Entity goblin = world.createEntity("哥布林", "goblin");
        goblin.setAttr("hp", 10);
        goblin.setAttr("defense", 2);
        TestWorld.place(world, goblin, 4, 4);

        return world;
    }

    private static Entity firstByPrototype(World world, String prototype) {
        return world.findByPrototype(prototype).get(0);
    }

    private static RuleEngine engine() {
        return new RuleEngine(RuleLoader.loadSet("/rules/index.yaml"),
                com.textrpg.core.content.load.TemplateLoader.load().capabilities());
    }

    @Test
    void attackDealsStrengthDamage() {
        World world = worldWithFighterAndGoblin();
        Entity player = firstByPrototype(world, "player");
        Entity goblin = firstByPrototype(world, "goblin");

        HandleResult result = engine().handle(world, new Intent(player, null, "attack", goblin));

        assertTrue(result.isOk(), "应当有一条规则命中");
        new Applicator(world).apply(result.changes());

        assertEquals(6.0, goblin.attr("hp", 0.0), 1e-9, "10 - max(0, 6 - 2) = 6");
    }

    @Test
    void unknownActionIsReportedNotThrown() {
        World world = worldWithFighterAndGoblin();
        Entity player = firstByPrototype(world, "player");
        Entity goblin = firstByPrototype(world, "goblin");

        HandleResult result = engine().handle(world, new Intent(player, null, "dance", goblin));

        assertEquals(HandleResult.Status.UNKNOWN_ACTION, result.status());
        assertTrue(result.changes().isEmpty());
    }

    @Test
    void numericAttrIsAlwaysDouble() {
        Entity e = new Entity(1, "测试", "test");
        e.setAttr("fromLiteral", 5);
        e.setAttr("fromBoxed", Integer.valueOf(7));

        assertEquals(Double.class, e.attr("fromLiteral").getClass());
        assertEquals(Double.class, e.attr("fromBoxed").getClass());
        assertEquals(7.0, e.attr("fromBoxed", 0.0), 1e-9);
    }
}
