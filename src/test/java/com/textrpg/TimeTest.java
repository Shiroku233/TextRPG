package com.textrpg;

import com.textrpg.core.component.Entity;
import com.textrpg.core.model.world.World;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 时钟与状态到期。
 * <p>
 * 关键约定：{@code advance} 只**发现**到期，不自己删属性 ——
 * 删除要由调用方构造 Change 交给 Applicator，否则定时器会绕过唯一写入口。
 */
class TimeTest {

    private static Entity withBurning(World world) {
        Entity stick = world.createEntity("木棍", "item/stick");
        stick.setAttr("burning", true);
        stick.setAttr("burning_until", 100.0);
        return stick;
    }

    @Test
    void clockStartsAtZero() {
        assertEquals(0, new World().now());
    }

    @Test
    void advanceMovesTheClock() {
        World world = new World();

        world.advance(10);
        world.advance(5);

        assertEquals(15, world.now());
    }

    @Test
    void advanceReportsNothingBeforeDeadline() {
        World world = new World();
        withBurning(world);

        assertTrue(world.advance(99).isEmpty());
    }

    @Test
    void advanceReportsStatusAtDeadline() {
        World world = new World();
        Entity stick = withBurning(world);

        List<World.Expired> expired = world.advance(100);

        assertEquals(1, expired.size());
        assertEquals(stick, expired.get(0).entity());
        assertEquals("burning", expired.get(0).status());
    }

    @Test
    void advanceIsIdempotentOncePastDeadline() {
        // 没有调用方去删属性时，同一个状态会被反复报告 ——
        // 这不是 bug，而正是"发现与删除分离"的证据。
        World world = new World();
        withBurning(world);

        assertEquals(1, world.advance(100).size());
        assertEquals(1, world.advance(1).size(), "删不删是调用方的事");
    }

    @Test
    void zeroOrNegativeAdvanceDoesNotMoveClock() {
        World world = new World();
        withBurning(world);

        world.advance(0);
        world.advance(-5);

        assertEquals(0, world.now());
        assertTrue(world.advance(0).isEmpty());
    }
}
