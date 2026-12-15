package com.textrpg;

import com.textrpg.app.Session;
import com.textrpg.core.component.Cell;
import com.textrpg.core.component.Change;
import com.textrpg.core.component.Entity;
import com.textrpg.core.component.Intent;
import com.textrpg.core.content.load.TemplateLoader;
import com.textrpg.core.engine.HandleResult;
import com.textrpg.core.engine.RuleEngine;
import com.textrpg.core.model.rule.Rule;
import com.textrpg.core.model.rule.RuleLoader;
import com.textrpg.core.model.world.World;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * S1：接水与钓鱼。
 * <p>
 * 两个契约：
 * <ul>
 *   <li>接水要求"手上有瓶子 + 身边有水"；</li>
 *   <li>钓鱼是 30%，且成功/失败互斥（exclusive 不能让两条规则各掷一次）。</li>
 * </ul>
 */
class FishingTest {

    @Test
    void fillNeedsBottleAndNearbyWater() {
        Session session = new Session();
        session.execute("take 玻璃瓶");

        // 溪水在 (14,10)-(17,10)；站到它旁边
        movePlayer(session, 13, 10);

        List<String> lines = session.execute("fill 玻璃瓶");

        Entity bottle = session.world().findByName("玻璃瓶").stream()
                .filter(e -> com.textrpg.core.model.world.Containers.inHand(
                        session.world(), session.player(), e))
                .findFirst().orElseThrow();

        assertEquals(Boolean.TRUE, bottle.attr("water"), "瓶子里有水了");
        assertTrue(session.player().hasAttr("wet"), "接水会弄湿手");
        assertTrue(lines.stream().anyMatch(l -> l.contains("气泡")), lines.toString());
    }

    @Test
    void fillFailsAwayFromWater() {
        Session session = new Session();
        session.execute("take 玻璃瓶");

        List<String> lines = session.execute("fill 玻璃瓶");

        assertTrue(lines.stream().noneMatch(l -> l.contains("气泡")), "没有水不该成功：" + lines);
    }

    private static void movePlayer(Session session, int x, int y) {
        World world = session.world();
        Entity space = world.locationOf(session.player()).orElseThrow();
        world.move(session.player(), space, new Cell(x, y));
    }

    // ---------------- 概率 ----------------

    /**
     * 用固定种子跑 200 次，验证：
     * 1. 每次恰好一条叙述（成功的规则命中后不再走失败规则）；
     * 2. 成功率在 30% 附近。
     */
    @Test
    void fishIsThirtyPercentAndBranchesAreExclusive() {
        World world = new World();
        Entity shore = world.createEntity("岸边", "place/room");
        shore.setAttr("grid_width", 6);
        shore.setAttr("grid_height", 6);

        Entity water = world.createEntity("溪水", "terrain/water");
        water.setAttr("terrain", true);
        world.move(water, shore, new Cell(4, 2));

        Entity player = world.createEntity("玩家", "player");
        world.move(player, shore, new Cell(3, 2));

        Entity rod = world.createEntity("鱼竿", "item/rod");
        world.move(rod, player);

        List<Rule> rules = RuleLoader.load("/rules/water.yaml");
        RuleEngine engine = new RuleEngine(rules,
                TemplateLoader.load().capabilities(), 12345L);

        int attempts = 200;
        int fish = 0;
        int narrates = 0;

        for (int i = 0; i < attempts; i++) {
            HandleResult result = engine.handle(world, new Intent(player, rod, "fish", null));
            for (Change change : result.changes()) {
                if (change instanceof Change.CreateEntity c
                        && "item/fish".equals(c.prototype())) {
                    fish++;
                }
                if (change instanceof Change.Narrate) {
                    narrates++;
                }
            }
        }

        assertEquals(attempts, narrates, "每次钓鱼恰好一条叙述（成功/失败互斥）");
        assertTrue(fish >= 40 && fish <= 80,
                "200 次里应当有 30% 左右钓到鱼，实际 " + fish);
    }

    @Test
    void fishNeedsWater() {
        World world = new World();
        Entity shore = world.createEntity("岸边", "place/room");
        shore.setAttr("grid_width", 6);
        shore.setAttr("grid_height", 6);

        Entity player = world.createEntity("玩家", "player");
        world.move(player, shore, new Cell(3, 2));

        Entity rod = world.createEntity("鱼竿", "item/rod");
        world.move(rod, player);

        RuleEngine engine = new RuleEngine(RuleLoader.load("/rules/water.yaml"),
                TemplateLoader.load().capabilities(), 1L);

        HandleResult result = engine.handle(world, new Intent(player, rod, "fish", null));

        assertTrue(result.changes().isEmpty(), "没有水时任何规则都不该命中");
    }
}
