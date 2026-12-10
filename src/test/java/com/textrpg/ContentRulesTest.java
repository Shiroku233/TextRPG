package com.textrpg;

import com.textrpg.core.component.Cell;
import com.textrpg.core.component.Entity;
import com.textrpg.app.Session;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 两个"自己写规则"的样板：
 * <ul>
 *   <li>{@code rest} —— 无目标动作 + 随机数 + 上限</li>
 *   <li>{@code smash} —— 能力驱动 + 派生造物</li>
 * </ul>
 */
class ContentRulesTest {

    @Test
    void restHealsWithSomeRandomness() {
        Session session = new Session();
        Entity player = session.player();
        session.world().setEntityAttr(player, "hp", 10.0);

        session.execute("rest");

        double hp = player.attr("hp", 0.0);
        assertTrue(hp >= 13.0 && hp <= 15.0, "3 + roll()*2 应当落在 [13,15]：" + hp);
    }

    @Test
    void restStopsAtMaxHp() {
        Session session = new Session();
        Entity player = session.player();
        session.world().setEntityAttr(player, "hp", 19.5);

        for (int i = 0; i < 5; i++) {
            session.execute("rest");
        }

        assertEquals(20.0, player.attr("hp", 0.0), 1e-9, "min(max_hp, ...) 应当封顶");
    }

    @Test
    void smashCreatesShardsWhereTheBottleWas() {
        Session session = new Session();
        Entity bottle = session.world().findByName("玻璃瓶").get(0);

        List<String> lines = session.execute("smash 玻璃瓶");

        assertTrue(lines.stream().anyMatch(l -> l.contains("瓶子碎了")), lines.toString());
        assertEquals(Boolean.TRUE, bottle.attr("broken"), "瓶子本身被标记为碎");

        Entity shard = session.world().findByName("玻璃碎片").get(0);
        assertEquals(new Cell(2, 4), session.world().cellOf(shard).orElseThrow(),
                "碎片继承瓶子的位置");
        assertEquals(0.2, shard.attr("mass", 0.0), 1e-9, "质量取一半");
        assertEquals(1.0, shard.attr("sharpness", 0.0), 1e-9);
    }

    @Test
    void smashOnlyWorksOnFragileThings() {
        // 木棍没有 FRAGILE 能力
        assertEquals(List.of("[提示] 条件不满足"), new Session().execute("smash 木棍"));
    }
}
