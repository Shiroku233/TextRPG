package com.textrpg;

import com.textrpg.core.component.Cell;
import com.textrpg.core.component.Entity;
import com.textrpg.app.Session;
import com.textrpg.core.model.world.World;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 地形交互：成对的门、地形槽、AI 避危险。
 */
class TerrainInteractionTest {

    @Test
    void pairedDoorsPutYouAtTheOtherDoor() {
        Session session = new Session();
        World world = session.world();
        Entity space = world.locationOf(session.player()).orElseThrow();

        // 小屋的门在 (9,5)，先站到它旁边
        world.move(session.player(), space, new Cell(8, 5));
        session.execute("enter 小屋的门");

        assertEquals(new Cell(4, 10), world.cellOf(session.player()).orElseThrow(),
                "进小屋的门 → 出现在仓房的门那格");
        assertTrue(world.standingOn(session.player())
                        .map(t -> "terrain/door".equals(t.prototype())).orElse(false),
                "站在另一扇门的门内槽里");
    }

    @Test
    void placePutsThingsIntoTheTerrainSlot() {
        Session session = new Session();
        World world = session.world();
        Entity space = world.locationOf(session.player()).orElseThrow();

        // 在玩家旁边临时立一面可挂东西的墙
        Entity wall = world.createEntity("测试墙", "terrain/wall");
        wall.setAttr("terrain", true);
        wall.setAttr("passable", false);
        wall.setAttr("item_slot", "挂点");
        world.move(wall, space, new Cell(2, 4));

        Entity stick = world.findByName("木棍").get(0);
        world.move(stick, session.player());   // 拿在手上

        session.execute("place 木棍 to 测试墙");

        Entity slot = world.parentOf(stick).orElseThrow();
        assertEquals("挂点", slot.attr("slot_name"), "放进了墙的挂点槽");
        assertEquals(wall, world.parentOf(slot).orElseThrow());
    }

    @Test
    void aiRefusesToStepIntoDangerousTerrain() {
        World world = TestWorld.room();
        Entity space = TestWorld.space(world);

        Entity water = world.createEntity("水", "terrain/water");
        water.setAttr("terrain", true);
        water.setAttr("passable", true);
        water.setAttr("danger", 2);
        water.setAttr("enter_slot", "水里");
        world.move(water, space, new Cell(2, 2));

        Entity goblin = world.createEntity("哥布林", "goblin");
        goblin.setAttr("hp", 10.0);
        goblin.setAttr("avoid_danger", true);
        TestWorld.place(world, goblin, 1, 2);

        world.move(goblin, space, new Cell(2, 2));

        assertEquals(new Cell(1, 2), world.cellOf(goblin).orElseThrow(),
                "会躲危险的生物不会主动进水");
    }

    @Test
    void playersCanStillStepIntoWater() {
        World world = TestWorld.room();
        Entity space = TestWorld.space(world);

        Entity water = world.createEntity("水", "terrain/water");
        water.setAttr("terrain", true);
        water.setAttr("passable", true);
        water.setAttr("danger", 2);
        water.setAttr("enter_slot", "水里");
        world.move(water, space, new Cell(2, 2));

        Entity player = world.createEntity("玩家", "player");
        player.setAttr("hp", 20.0);
        TestWorld.place(world, player, 1, 2);

        world.move(player, space, new Cell(2, 2));

        assertEquals(new Cell(2, 2), world.cellOf(player).orElseThrow());
        assertFalse(world.standingOn(player).isEmpty(), "进了水的槽");
    }
}
