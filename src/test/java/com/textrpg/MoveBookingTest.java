package com.textrpg;

import com.textrpg.app.Session;
import com.textrpg.core.component.Cell;
import com.textrpg.core.component.Entity;
import com.textrpg.core.model.world.World;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 移动预约：移动在"到达时刻"才生效，途中 AI 按旧位置行动。
 */
class MoveBookingTest {

    @Test
    void travelTimeComesFromSpeed() {
        Session session = new Session(false);
        session.player().setAttr("speed", 3);

        session.execute("move 东");

        assertEquals(3, session.world().now(), "移动耗时 = 自己的 speed");
        assertEquals(new Cell(4, 4), session.world().cellOf(session.player()).orElseThrow());
    }

    @Test
    void attackDuringMoveHappensAtTheOldPosition() {
        Session session = new Session(true);
        World world = session.world();
        Entity space = world.locationOf(session.player()).orElseThrow();
        world.move(session.player(), space, new Cell(10, 10));

        Entity wolf = world.findByName("狼").get(0);
        wolf.setAttr("hunting", true);
        wolf.setAttr("prey_id", session.player().id());
        world.move(wolf, space, new Cell(11, 10));

        double before = session.player().attr("hp", 0.0);
        List<String> lines = session.execute("move 西");

        assertTrue(session.player().attr("hp", 0.0) < before,
                "狼应当在玩家还在旧格时咬到：" + lines);
        assertEquals(new Cell(9, 10), world.cellOf(session.player()).orElseThrow(),
                "没死的话，移动应当照常完成");
    }

    @Test
    void deathDuringMoveCancelsTheArrival() {
        Session session = new Session(true);
        World world = session.world();
        Entity space = world.locationOf(session.player()).orElseThrow();
        world.move(session.player(), space, new Cell(10, 10));

        Entity wolf = world.findByName("狼").get(0);
        wolf.setAttr("hunting", true);
        wolf.setAttr("prey_id", session.player().id());
        world.move(wolf, space, new Cell(11, 10));
        session.player().setAttr("hp", 3);

        session.execute("move 西");

        assertTrue(session.player().attr("hp", 0.0) > 3, "应当在重生石满血复活");
        assertEquals(new Cell(1, 1), world.cellOf(session.player()).orElseThrow(),
                "死在中途就不该到达目的地");
    }

    @Test
    void blockedArrivalStaysPutAndExplains() {
        Session session = new Session(false);
        World world = session.world();
        Entity space = world.locationOf(session.player()).orElseThrow();

        Entity wall = world.createEntity("墙", "terrain/wall");
        wall.setAttr("terrain", true);
        wall.setAttr("passable", false);
        world.move(wall, space, new Cell(4, 4));

        List<String> lines = session.execute("move 东");

        assertEquals(new Cell(3, 4), world.cellOf(session.player()).orElseThrow(),
                "到不了就停在原地");
        assertEquals(5, world.now(), "时间照花");
        assertTrue(lines.stream().anyMatch(l -> l.contains("走不过去")), lines.toString());
    }
}
