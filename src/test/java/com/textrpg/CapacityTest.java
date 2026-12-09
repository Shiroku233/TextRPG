package com.textrpg;

import com.textrpg.component.Entity;
import com.textrpg.game.Session;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 容量：手按件数，背包按质量。
 * <p>
 * 两条限制的"单位"不同，是因为直觉不同：手就两只，跟轻重无关；
 * 背包能装多少取决于有多重。
 */
class CapacityTest {

    private static Entity byName(Session session, String name) {
        return session.world().findByName(name).get(0);
    }

    @Test
    void handHoldsAtMostTwoItems() {
        Session session = new Session();
        session.execute("take 木棍");
        session.execute("take 石子");

        List<String> lines = session.execute("take 匕首");

        assertEquals(List.of("手上拿不下了"), lines);
    }

    @Test
    void handCapacityComesFromData() {
        Session session = new Session();
        session.world().setEntityAttr(
                session.world().findByPrototype("player").get(0), "hand_capacity", 1.0);

        session.execute("take 木棍");
        List<String> lines = session.execute("take 石子");

        assertEquals(List.of("手上拿不下了"), lines, "把上限改小，限制立刻变严");
    }

    @Test
    void bagIsLimitedByMass() {
        Session session = new Session();

        // 石头 5.0，正好等于背包上限
        session.execute("bag 石头");
        List<String> lines = session.execute("bag 木棍");

        assertEquals(List.of("背包放不下了"), lines, "5.0 + 0.3 超了");
    }

    @Test
    void bagTakesItemDirectlyFromTheGround() {
        Session session = new Session();
        Entity stick = byName(session, "木棍");

        session.execute("bag 木棍");

        assertEquals("bag", stick.attr("slot"), "一步到位，不用先 take");
        boolean carried = session.world().locationOf(stick)
                .map(location -> location.id() == session.player().id())
                .orElse(false);
        assertTrue(carried, "已经在身上了");
    }

    @Test
    void stowRespectsBagCapacityToo() {
        Session session = new Session();
        session.execute("bag 石头");   // 背包 5.0
        session.execute("take 木棍");  // 手上 0.3

        assertEquals(List.of("背包放不下了"), session.execute("stow 木棍"));
    }

    @Test
    void holdRespectsHandCapacity() {
        Session session = new Session();
        session.execute("bag 木棍");
        session.execute("take 石子");
        session.execute("take 匕首");

        List<String> lines = session.execute("hold 木棍");

        assertEquals(List.of("手上拿不下了"), lines);
    }
}
