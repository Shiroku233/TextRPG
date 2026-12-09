package com.textrpg;

import com.textrpg.component.Entity;
import com.textrpg.game.World;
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
 */
class WorldLocationTest {

    private static World worldWithRoom() {
        World world = new World();
        world.createEntity("空地", "place/room");
        return world;
    }

    private static Entity room(World world) {
        return world.findByName("空地").get(0);
    }

    @Test
    void movePutsEntityInsideSpace() {
        World world = worldWithRoom();
        Entity room = room(world);
        Entity stick = world.createEntity("木棍", "item/stick");

        world.move(stick, room);

        assertEquals(room, world.locationOf(stick).orElseThrow());
        assertEquals(List.of(stick), world.contents(room));
    }

    @Test
    void orphanHasNoLocation() {
        World world = worldWithRoom();
        Entity stick = world.createEntity("木棍", "item/stick");

        assertTrue(world.locationOf(stick).isEmpty());
    }

    @Test
    void movingUpdatesBothSides() {
        World world = worldWithRoom();
        Entity room = room(world);
        Entity bag = world.createEntity("背包", "item/bag");
        Entity stick = world.createEntity("木棍", "item/stick");

        world.move(stick, room);
        world.move(stick, bag);

        assertEquals(List.of(), world.contents(room), "旧位置不再包含它");
        assertEquals(List.of(stick), world.contents(bag));
    }

    @Test
    void hereExcludesSelf() {
        World world = worldWithRoom();
        Entity room = room(world);
        Entity player = world.createEntity("玩家", "player");
        Entity goblin = world.createEntity("哥布林", "goblin");

        world.move(player, room);
        world.move(goblin, room);

        assertEquals(List.of(goblin), world.here(player));
    }

    @Test
    void movingIntoOwnDescendantIsRejected() {
        World world = worldWithRoom();
        Entity room = room(world);
        Entity bag = world.createEntity("背包", "item/bag");

        world.move(bag, room);          // 背包 在 空地 里

        // 把 空地 塞进它自己的子孙 —— 成环，必须拒绝
        assertThrows(IllegalArgumentException.class, () -> world.move(room, bag));
    }

    @Test
    void movingToNullDetaches() {
        World world = worldWithRoom();
        Entity room = room(world);
        Entity stick = world.createEntity("木棍", "item/stick");
        world.move(stick, room);

        world.move(stick, null);

        assertTrue(world.locationOf(stick).isEmpty());
        assertEquals(List.of(), world.contents(room));
    }
}
