package com.textrpg;

import com.textrpg.core.component.Cell;
import com.textrpg.core.component.Entity;
import com.textrpg.core.model.world.World;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * 网格与距离。
 * <p>
 * 距离用切比雪夫：对角相邻算 1。"周围 8 格"都是距离 1，符合直觉。
 * 不可比（不同空间 / 没坐标）返回 -1，让规则能当普通数值判断。
 */
class GridTest {

    @Test
    void distanceIsChebyshev() {
        World world = TestWorld.room();
        Entity a = world.createEntity("A", "test");
        Entity b = world.createEntity("B", "test");
        Entity c = world.createEntity("C", "test");

        TestWorld.place(world, a, 2, 2);
        TestWorld.place(world, b, 3, 3);   // 对角
        TestWorld.place(world, c, 5, 2);   // 横向 3 格

        assertEquals(1.0, world.distance(a, b), 1e-9);
        assertEquals(3.0, world.distance(a, c), 1e-9);
    }

    @Test
    void distanceAcrossSpacesIsMinusOne() {
        World world = TestWorld.room();
        Entity room2 = world.createEntity("另一个房间", "place/room");
        room2.setAttr("grid_width", 4);
        room2.setAttr("grid_height", 4);

        Entity a = world.createEntity("A", "test");
        Entity b = world.createEntity("B", "test");
        TestWorld.place(world, a, 1, 1);
        world.move(b, room2, new Cell(1, 1));

        assertEquals(-1.0, world.distance(a, b), 1e-9);
    }

    @Test
    void carriedThingSharesItsCarrierCell() {
        World world = TestWorld.room();
        Entity a = world.createEntity("A", "test");
        Entity carried = world.createEntity("B", "test");
        TestWorld.place(world, a, 1, 1);

        world.move(carried, a);   // 挂在别的实体上，自己没有坐标

        assertEquals(0.0, world.distance(a, carried), 1e-9, "位置继承携带者");
        assertEquals(new Cell(1, 1), world.cellOf(carried).orElseThrow());
    }

    @Test
    void movingIntoGridRequiresCell() {
        World world = TestWorld.room();
        Entity item = world.createEntity("石头", "test");

        assertThrows(IllegalArgumentException.class,
                () -> world.move(item, TestWorld.space(world)));
    }

    @Test
    void outOfBoundsIsRejected() {
        World world = TestWorld.room();   // 8x8
        Entity item = world.createEntity("石头", "test");

        assertThrows(IllegalArgumentException.class,
                () -> world.move(item, TestWorld.space(world), new Cell(8, 0)));
        assertThrows(IllegalArgumentException.class,
                () -> world.move(item, TestWorld.space(world), new Cell(-1, 0)));
    }

    @Test
    void contentsAtFiltersByCell() {
        World world = TestWorld.room();
        Entity a = world.createEntity("A", "test");
        Entity b = world.createEntity("B", "test");
        TestWorld.place(world, a, 1, 1);
        TestWorld.place(world, b, 2, 2);

        List<Entity> cell = world.contentsAt(TestWorld.space(world), new Cell(1, 1));

        assertEquals(List.of(a), cell);
    }

    @Test
    void pickedUpItemsFollowTheCarrier() {
        World world = TestWorld.room();
        Entity player = world.createEntity("玩家", "player");
        Entity item = world.createEntity("石头", "test");
        TestWorld.place(world, player, 1, 1);
        TestWorld.place(world, item, 1, 1);

        world.move(item, player);   // 拿在手上

        assertEquals(new Cell(1, 1), world.cellOf(item).orElseThrow(),
                "坐标跟着携带者走");
        assertFalse(world.isOnGround(item), "但不再出现在地图格子上");
    }
}
