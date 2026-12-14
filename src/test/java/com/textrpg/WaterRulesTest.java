package com.textrpg;

import com.textrpg.core.component.Cell;
import com.textrpg.core.component.Change;
import com.textrpg.core.component.Entity;
import com.textrpg.core.component.Intent;
import com.textrpg.core.content.load.TemplateLoader;
import com.textrpg.core.engine.HandleResult;
import com.textrpg.core.engine.RuleEngine;
import com.textrpg.core.model.rule.RuleLoader;
import com.textrpg.core.model.world.World;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 水的状态规则：在水里才溺水，离开水不再扣血；湿透会续期。
 */
class WaterRulesTest {

    private static RuleEngine engine() {
        return new RuleEngine(RuleLoader.loadSet("/rules/index.yaml"),
                TemplateLoader.load().capabilities(), 1L);
    }

    private static World world(boolean inWater) {
        World world = new World();
        Entity room = world.createEntity("房间", "place/room");
        room.setAttr("grid_width", 8);
        room.setAttr("grid_height", 8);

        Entity water = world.createEntity("水", "terrain/water");
        water.setAttr("terrain", true);
        water.setAttr("passable", true);
        water.setAttr("enter_slot", "水里");
        world.move(water, room, new Cell(3, 3));

        Entity player = world.createEntity("玩家", "player");
        player.setAttr("hp", 20);
        world.move(player, room, inWater ? new Cell(3, 3) : new Cell(2, 3));
        return world;
    }

    private static Entity player(World world) {
        return world.findByName("玩家").get(0);
    }

    @Test
    void wetTickRefreshesWetAndAddsDrowning() {
        World world = world(true);
        Entity player = player(world);

        HandleResult result = engine().handle(world,
                new Intent(player, null, "wet_tick", player));

        assertTrue(result.changes().stream().anyMatch(c ->
                        c instanceof Change.StatusAdd s && "drowning".equals(s.status())),
                result.changes().toString());
        assertTrue(result.changes().stream().anyMatch(c ->
                        c instanceof Change.StatusAdd s && "wet".equals(s.status())
                                && s.seconds() == 600),
                "在水里潮湿要续到 600 秒：" + result.changes());
    }

    @Test
    void drowningDamagesOnlyInWater() {
        World world = world(true);
        Entity player = player(world);

        HandleResult inWater = engine().handle(world,
                new Intent(player, null, "drown_tick", player));
        assertTrue(inWater.changes().stream().anyMatch(c ->
                        c instanceof Change.AddAttr a && "hp".equals(a.key())),
                "水里要掉血：" + inWater.changes());

        World dry = world(false);
        Entity dryPlayer = player(dry);
        dryPlayer.setAttr("drowning", true);
        HandleResult outOfWater = engine().handle(dry,
                new Intent(dryPlayer, null, "drown_tick", dryPlayer));

        assertTrue(outOfWater.changes().stream().noneMatch(c ->
                        c instanceof Change.AddAttr a && "hp".equals(a.key())),
                "离开水后不该继续掉血：" + outOfWater.changes());
        assertTrue(outOfWater.changes().stream().anyMatch(c ->
                        c instanceof Change.StatusRemove s && "drowning".equals(s.status())),
                "离开水后下一跳要清掉溺水：" + outOfWater.changes());
    }
}
