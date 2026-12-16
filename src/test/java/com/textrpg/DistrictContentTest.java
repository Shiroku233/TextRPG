package com.textrpg;

import com.textrpg.core.component.Entity;
import com.textrpg.app.Session;
import com.textrpg.core.model.world.Stacks;
import com.textrpg.core.model.world.World;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * district1 的内容：村民、野兔、鹿、木箱里的苹果、树下掉的果子。
 */
class DistrictContentTest {

    @Test
    void chestHoldsTheApples() {
        Session session = new Session();
        World world = session.world();

        Entity chest = world.findByName("木箱").get(0);
        List<Entity> inside = world.contents(chest);

        assertEquals(1, inside.size(), "木箱里的两个苹果应当整理成一个堆叠体");
        Entity stack = inside.get(0);
        assertTrue(Stacks.isStack(stack), "木箱直接内容物应是堆叠体");
        assertEquals(2, Stacks.count(stack), "堆叠体数量是两个真实苹果");
        assertEquals(2, world.contents(stack).size(), "堆叠体内部有两个真实物品实体");
        assertTrue(world.contents(stack).stream().allMatch(e -> "item/apple".equals(e.prototype())));
        assertEquals(Boolean.TRUE, chest.attr("container"));
    }

    @Test
    void applesOnTheGroundAreLoose() {
        Session session = new Session();
        Entity apple = session.world().findByName("苹果").stream()
                .filter(e -> session.world().isOnGround(e))
                .findFirst().orElseThrow();

        assertTrue(apple.attr("nutrition", 0.0) > 0);
    }

    @Test
    void villagersAndAnimalsExist() {
        Session session = new Session();
        World world = session.world();

        assertFalse(world.findByName("村民甲").isEmpty());
        assertFalse(world.findByName("村民乙").isEmpty());
        assertFalse(world.findByName("野兔").isEmpty());
        assertFalse(world.findByName("鹿").isEmpty());
    }

    @Test
    void deerStandsUnderATree() {
        Session session = new Session();
        World world = session.world();

        Entity deer = world.findByName("鹿").get(0);
        Entity terrain = world.standingOn(deer).orElseThrow();

        assertEquals("terrain/tree", terrain.prototype());
        assertEquals(Boolean.TRUE, deer.hasAttr("under_tree"), "进树就带在树下");
    }

    @Test
    void animalsAreNotOnTheVillagePath() {
        Session session = new Session();
        World world = session.world();

        // 动物离哥布林远一些，避免抢走 AI 的仇恨目标
        Entity goblin = world.findByName("哥布林").get(0);
        for (String name : List.of("村民甲", "村民乙", "野兔", "鹿")) {
            Entity other = world.findByName(name).get(0);
            assertTrue(world.distance(goblin, other) > 3,
                    name + " 应当在哥布林视野之外");
        }
        assertFalse(world.findByName("鹿").isEmpty());
    }
}
