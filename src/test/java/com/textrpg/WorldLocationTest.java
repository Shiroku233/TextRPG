package com.textrpg;

import com.textrpg.core.component.Cell;
import com.textrpg.core.component.Entity;
import com.textrpg.core.model.world.World;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 位置树：谁在哪、这里有什么、附近有谁。
 * <p>
 * 位置是**树**不是图：每个实体最多一个父，"一个东西不能同时在两个地方"
 * 由"只有一个 parent"天然保证。
 * <p>
 * 有网格的空间才叫"空间"（`locationOf` 沿父链找有网格的祖先）；
 * 容器、槽、背包都只是中间的父节点。
 */
class WorldLocationTest {

    @Test
    void movePutsEntityInsideSpace() {
        World world = TestWorld.room();
        Entity room = TestWorld.space(world);
        Entity stick = world.createEntity("木棍", "item/stick");

        TestWorld.place(world, stick, 2, 2);

        assertEquals(room, world.locationOf(stick).orElseThrow());
        assertEquals(List.of(stick), world.contents(room));
    }

    @Test
    void orphanHasNoLocation() {
        World world = TestWorld.room();
        Entity stick = world.createEntity("木棍", "item/stick");

        assertTrue(world.locationOf(stick).isEmpty());
    }

    @Test
    void movingUpdatesBothSides() {
        World world = TestWorld.room();
        Entity room = TestWorld.space(world);
        Entity bag = world.createEntity("背包", "item/bag");
        Entity stick = world.createEntity("木棍", "item/stick");

        TestWorld.place(world, stick, 2, 2);
        TestWorld.place(world, bag, 1, 1);
        world.move(stick, bag);

        assertEquals(List.of(bag), world.contents(room), "旧位置不再直接包含它");
        assertEquals(List.of(stick), world.contents(bag));
        assertEquals(room, world.locationOf(stick).orElseThrow(), "空间解析仍然到房间");
    }

    @Test
    void hereExcludesSelf() {
        World world = TestWorld.room();
        Entity player = world.createEntity("玩家", "player");
        Entity goblin = world.createEntity("哥布林", "goblin");

        TestWorld.place(world, player, 1, 1);
        TestWorld.place(world, goblin, 1, 1);

        assertEquals(List.of(goblin), world.here(player));
    }

    @Test
    void movingIntoOwnDescendantIsRejected() {
        World world = TestWorld.room();
        Entity room = TestWorld.space(world);
        Entity bag = world.createEntity("背包", "item/bag");

        TestWorld.place(world, bag, 1, 1);

        assertThrows(IllegalArgumentException.class, () -> world.move(room, bag));
    }

    @Test
    void movingToNullDetaches() {
        World world = TestWorld.room();
        Entity room = TestWorld.space(world);
        Entity stick = world.createEntity("木棍", "item/stick");
        TestWorld.place(world, stick, 2, 2);

        world.move(stick, null);

        assertTrue(world.locationOf(stick).isEmpty());
        assertEquals(List.of(), world.contents(room));
    }

    @Test
    void carriedThingsInheritTheirCarrierCell() {
        World world = TestWorld.room();
        Entity player = world.createEntity("玩家", "player");
        Entity stick = world.createEntity("木棍", "item/stick");

        TestWorld.place(world, player, 3, 3);
        world.move(stick, player);

        assertEquals(new Cell(3, 3), world.cellOf(stick).orElseThrow(), "位置继承携带者");
        assertEquals(world.locationOf(player).orElseThrow(),
                world.locationOf(stick).orElseThrow(), "空间仍是同一个");
        assertTrue(!world.isOnGround(stick), "拿在手上的不上地图");
    }
}
