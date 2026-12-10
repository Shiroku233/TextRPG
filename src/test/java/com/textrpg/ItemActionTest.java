package com.textrpg;

import com.textrpg.core.component.Entity;
import com.textrpg.core.component.Intent;
import com.textrpg.core.engine.Applicator;
import com.textrpg.core.engine.HandleResult;
import com.textrpg.core.engine.RuleEngine;
import com.textrpg.core.model.world.World;
import com.textrpg.core.model.rule.RuleLoader;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 物品动作：折断 / 点燃。
 * <p>
 * 这两个动词没有注册表——{@code Game} 把玩家输入的第一个词直接当 action，
 * 所以只要规则里写了 {@code action: break}，输入 {@code break 木棍} 就能触发。
 * <p>
 * 控制台只打印 hp，看不到 broken / burning，所以这些断言是唯一能证明效果生效的地方。
 */
class ItemActionTest {

    private static World world() {
        World world = TestWorld.room();

        Entity player = world.createEntity("玩家", "player");
        player.setAttr("strength", 6);
        TestWorld.place(world, player, 3, 4);

        Entity stick = world.createEntity("木棍", "item/stick");
        stick.setAttr("mass", 0.3);
        stick.setAttr("toughness", 4);
        stick.setAttr("ignition_point", 300);
        stick.setAttr("sharpness", 0);
        stick.setAttr("breakable", true);
        stick.setAttr("break_into", "item/stick");
        stick.setAttr("break_name", "断木棍");
        stick.setAttr("break_ratio", 0.5);
        stick.setAttr("break_sharpness", 1.0);
        TestWorld.place(world, stick, 3, 5);

        Entity goblin = world.createEntity("哥布林", "goblin");
        goblin.setAttr("hp", 10);
        goblin.setAttr("defense", 2);
        TestWorld.place(world, goblin, 4, 4);

        // 火种：点火现在需要"手边有火"
        Entity flint = world.createEntity("火石", "item/flint");
        flint.setAttr("fire_source", true);
        TestWorld.place(world, flint, 4, 3);

        return world;
    }

    private static Entity byName(World world, String name) {
        return world.findByName(name).get(0);
    }

    private static HandleResult act(World world, String action, String targetName) {
        Entity player = byName(world, "玩家");
        Entity target = byName(world, targetName);

        // 规则拆成了多个文件，必须走索引加载，否则拿不到 break/ignite
        RuleEngine engine = new RuleEngine(RuleLoader.loadSet("/rules/index.yaml"),
                com.textrpg.core.content.load.TemplateLoader.load().capabilities());
        HandleResult result = engine.handle(world, new Intent(player, null, action, target));
        new Applicator(world).apply(result.changes());
        return result;
    }

    @Test
    void breakHalvesMassAndMarksBroken() {
        World world = world();
        Entity stick = byName(world, "木棍");

        HandleResult result = act(world, "break", "木棍");

        assertTrue(result.isOk());
        assertEquals(Boolean.TRUE, stick.attr("broken"), "应当被标记为折断");
        assertEquals(0.15, stick.attr("mass", 0.0), 1e-9, "质量减半：0.3 → 0.15");
    }

    @Test
    void igniteMarksBurning() {
        World world = world();
        Entity stick = byName(world, "木棍");

        HandleResult result = act(world, "ignite", "木棍");

        assertTrue(result.isOk());
        assertEquals(Boolean.TRUE, stick.attr("burning"), "应当被标记为燃烧中");
    }

    @Test
    void breakNeedsToughness() {
        World world = world();

        HandleResult result = act(world, "break", "哥布林");

        assertEquals(HandleResult.Status.NO_CONDITION, result.status(),
                "哥布林没有 toughness，折断规则不应命中");
        assertTrue(result.changes().isEmpty());
    }

    @Test
    void igniteNeedsIgnitionPoint() {
        World world = world();

        HandleResult result = act(world, "ignite", "哥布林");

        assertEquals(HandleResult.Status.NO_CONDITION, result.status(),
                "哥布林没有 ignition_point，点燃规则不应命中");
    }

    /**
     * 第 5 批的核心验收：折断产生第二段，且总质量守恒。
     * <p>
     * 第 4 批时这条断言是"只有 1 段"（记录缺口），现在翻过来了。
     */
    @Test
    void breakCreatesSecondHalfWithConservedMass() {
        World world = world();
        act(world, "break", "木棍");

        List<Entity> sticks = world.findByPrototype("item/stick");
        assertEquals(2, sticks.size(), "折断应当得到两段");

        double total = sticks.stream().mapToDouble(e -> e.attr("mass", 0.0)).sum();
        assertEquals(0.3, total, 1e-9, "两段质量之和仍为 0.3");
    }

    @Test
    void createdHalfGetsComputedAttrs() {
        World world = world();
        act(world, "break", "木棍");

        Entity half = byName(world, "断木棍");

        assertEquals("item/stick", half.prototype());
        assertEquals(0.15, half.attr("mass", 0.0), 1e-9, "覆盖：0.3 * 0.5");
        assertEquals(1.0, half.attr("sharpness", 0.0), 1e-9, "覆盖：字面量");
        assertEquals(4.0, half.attr("toughness", 0.0), 1e-9, "继承：原物的 toughness");
        assertEquals(300.0, half.attr("ignition_point", 0.0), 1e-9,
                "继承：原物的燃点 —— 没有它，断木棍点不着");
    }

    @Test
    void brokenHalfIsNotItselfBroken() {
        World world = world();
        act(world, "break", "木棍");

        // broken 是同一批效果里才写到原物上的，派生发生在写入之前，所以新的一段是完好的
        assertEquals(null, byName(world, "断木棍").attr("broken"));
    }

    @Test
    void secondHalfCanBeBrokenAgain() {
        World world = world();
        act(world, "break", "木棍");
        act(world, "break", "断木棍");

        // 原木棍 + 第一段 + 第二段 = 3
        assertEquals(3, world.findByPrototype("item/stick").size(),
                "新实体也带 toughness，应当能被继续折断");
    }
}
