package com.textrpg;

import com.textrpg.core.component.Cell;
import com.textrpg.core.component.Entity;
import com.textrpg.app.Session;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 投掷：这一批新内容里唯一的新动词。
 * <p>
 * 它同时用到了前面几步搭好的东西：手持校验（W3 的 slot）、距离（W2）、
 * 能力（HEAVY）、移动（W1）、叙述（NARRATE）。
 */
class ThrowTest {

    private static Entity byName(Session session, String name) {
        return session.world().findByName(name).get(0);
    }

    @Test
    void stoneHitsAndLandsAtTheTargetCell() {
        Session session = new Session();
        Entity stone = byName(session, "石子");
        Entity goblin = byName(session, "哥布林");

        session.execute("take 石子");
        List<String> lines = session.execute("throw 石子 to 哥布林");

        assertTrue(lines.stream().anyMatch(l -> l.contains("投掷命中")), lines.toString());
        assertEquals(7.0, goblin.attr("hp", 0.0), 1e-9, "伤害 = 质量 0.1 * 30 = 3");
        assertEquals(Cell.class, session.world().cellOf(stone).orElseThrow().getClass());
        assertEquals(new Cell(4, 4), session.world().cellOf(stone).orElseThrow(),
                "扔完东西落在目标脚下");
    }

    @Test
    void thrownItemLeavesTheHand() {
        Session session = new Session();
        Entity stone = byName(session, "石子");

        session.execute("take 石子");
        session.execute("throw 石子 to 哥布林");

        boolean stillCarried = session.world().locationOf(stone)
                .map(location -> location.id() == session.player().id())
                .orElse(false);
        assertEquals(false, stillCarried, "扔出去就不在手里了");
    }

    @Test
    void heavyStoneCannotBeThrown() {
        Session session = new Session();
        session.execute("take 石头");

        // 质量 5，HEAVY 能力让投掷规则不成立
        assertEquals(List.of("[提示] 条件不满足"), session.execute("throw 石头 to 哥布林"));
    }

    @Test
    void targetBeyondRangeIsRejected() {
        Session session = new Session();
        session.execute("take 石子");

        // 稻草人在 (7,7)，玩家在 (3,4)，距离 4 > 射程 3
        assertEquals(List.of("[提示] 条件不满足"), session.execute("throw 石子 to 稻草人"));
    }

    @Test
    void cannotThrowSomethingNotInHand() {
        Session session = new Session();
        Entity stone = byName(session, "石子");

        assertEquals(List.of("[提示] 条件不满足"),
                session.execute("throw 石子 to 哥布林"));
    }

    @Test
    void throwTakesTime() {
        Session session = new Session();
        session.execute("take 石子");          // 5 秒
        long before = session.world().now();

        session.execute("throw 石子 to 哥布林");   // 5 秒

        assertEquals(before + 5, session.world().now());
    }
}
