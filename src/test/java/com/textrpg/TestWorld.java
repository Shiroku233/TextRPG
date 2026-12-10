package com.textrpg;

import com.textrpg.core.component.Cell;
import com.textrpg.core.component.Entity;
import com.textrpg.core.model.world.World;

/**
 * 测试用的小世界：一个 8x8 的房间。
 * <p>
 * W2 之后战斗规则带距离条件，没位置的实体距离是 -1，规则自然不命中。
 * 所以凡是要验证"能打到人"的测试，都得先把东西放进房间。
 */
final class TestWorld {

    private TestWorld() {}

    static World room() {
        World world = new World();
        Entity room = world.createEntity("空地", "place/room");
        room.setAttr("grid_width", 8);
        room.setAttr("grid_height", 8);
        return world;
    }

    static Entity space(World world) {
        return world.findByName("空地").get(0);
    }

    static void place(World world, Entity entity, int x, int y) {
        world.move(entity, space(world), new Cell(x, y));
    }
}
