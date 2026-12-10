package com.textrpg;

import com.textrpg.core.component.Entity;
import com.textrpg.core.component.Intent;
import com.textrpg.core.engine.Applicator;
import com.textrpg.core.engine.HandleResult;
import com.textrpg.app.Session;
import com.textrpg.core.model.world.World;
import com.textrpg.core.engine.RuleEngine;
import com.textrpg.core.model.rule.RuleLoader;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 断的语义：先验证"造物时能否按目标材质决定原型与名字"。
 * <p>
 * 这一步决定后面的写法：能写表达式 → 一条通用规则搞定所有物品；
 * 不能 → 每类物品各写一条规则。
 */
class BreakSemanticsTest {

    @Test
    void createAcceptsExpressionsForPrototypeAndName() {
        World world = TestWorld.room();
        Entity player = world.createEntity("玩家", "player");
        TestWorld.place(world, player, 2, 2);

        Entity knife = world.createEntity("匕首", "item/knife");
        knife.setAttr("mass", 0.2);
        knife.setAttr("break_into", "item/broken_blade");
        knife.setAttr("break_name", "断刃");
        TestWorld.place(world, knife, 3, 2);

        RuleEngine engine = new RuleEngine(RuleLoader.load("/rules/expr-create.yaml"),
                com.textrpg.core.content.load.TemplateLoader.load().capabilities());
        HandleResult result = engine.handle(world, new Intent(player, null, "split", knife));
        new Applicator(world).apply(result.changes());

        assertTrue(result.isOk(), "规则应当命中：" + result.status());

        Entity piece = world.findByName("断刃").get(0);
        assertEquals("item/broken_blade", piece.prototype(),
                "prototype 应当由表达式算出，而不是写死的字面量");
        assertEquals(0.1, piece.attr("mass", 0.0), 1e-9);
    }

    /** 变残缺：匕首断了还是那把匕首，只是改名变钝。 */
    @Test
    void breakingAKnifeRenamesItInsteadOfCreatingSomething() {
        Session session = new Session();
        session.execute("take 匕首");
        session.execute("break 匕首");

        Entity knife = session.world().findByName("断匕首").get(0);

        assertEquals(1.0, knife.attr("sharpness", 0.0), 1e-9, "刃崩了，不再锋利");
        assertTrue(session.world().findByName("匕首").isEmpty(), "同一件东西，只是换了名字");
    }

    /** 掉部件：剑还在，但变成无刃铁剑；断刃成为新物品。 */
    @Test
    void breakingASwordLeavesABladeAndDullsTheSword() {
        Session session = new Session();
        session.execute("take 铁剑");
        session.execute("break 铁剑");

        Entity blade = session.world().findByName("断刃").get(0);
        Entity sword = session.world().findByName("无刃铁剑").get(0);

        assertEquals("item/broken_blade", blade.prototype());
        assertEquals(1.0, sword.attr("sharpness", 0.0), 1e-9);
        assertEquals(Boolean.TRUE, sword.attr("broken"));
    }

    /** 火种是点火的环境条件：没有火石就点不着。 */
    @Test
    void ignitionNeedsAFireSource() {
        Session session = new Session();
        session.world().destroyEntity(session.world().findByName("火石").get(0));

        assertEquals(List.of("[提示] 条件不满足"), session.execute("ignite 木棍"));
    }

    /** 规则内部字段不该出现在玩家看到的属性表里。 */
    @Test
    void lookHidesInternalRuleFields() {
        Session session = new Session();
        session.execute("take 匕首");
        session.execute("break 匕首");

        List<String> lines = session.execute("look 断匕首");

        assertTrue(lines.stream().noneMatch(l -> l.contains("break_")), lines.toString());
        assertTrue(lines.stream().anyMatch(l -> l.contains("锋利 = 1")), lines.toString());
    }
}
