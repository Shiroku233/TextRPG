package com.textrpg;

import com.textrpg.core.component.Cell;
import com.textrpg.core.component.Entity;
import com.textrpg.app.Session;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 移动：玩家按方向走。
 * <p>
 * 方向不是实体，所以走 {@code Intent.args}；规则读 {@code arg('dx')}。
 * 这里用不带 AI 的 Session，免得测试时的走位被 NPC 干扰。
 */
class MovementTest {

    private static Cell cellOf(Session session) {
        return session.world().cellOf(session.player()).orElseThrow();
    }

    @Test
    void movesOneCellInEachDirection() {
        Session session = new Session();
        assertEquals(new Cell(3, 4), cellOf(session));

        session.execute("move 北");
        assertEquals(new Cell(3, 3), cellOf(session));

        session.execute("move 东");
        assertEquals(new Cell(4, 3), cellOf(session));

        session.execute("move 东南");
        assertEquals(new Cell(5, 4), cellOf(session));
    }

    @Test
    void movingCostsTime() {
        Session session = new Session();

        session.execute("move 北");

        assertEquals(5, session.world().now());
    }

    @Test
    void cannotWalkOutOfTheGrid() {
        Session session = new Session();

        // 玩家在 (3,4)，往北走 3 步到 y=1（y=0 是围墙），再走一步应当被拒
        for (int i = 0; i < 3; i++) {
            session.execute("move 北");
        }
        assertEquals(new Cell(3, 1), cellOf(session));

        List<String> lines = session.execute("move 北");

        assertEquals(List.of("[叙述] 那边走不过去"), lines);
        assertEquals(new Cell(3, 1), cellOf(session), "没动");
    }

    @Test
    void unknownDirectionIsRejectedWithoutCostingTime() {
        Session session = new Session();

        List<String> lines = session.execute("move 上");

        assertTrue(lines.get(0).contains("方向只能是"), lines.toString());
        assertEquals(0, session.world().now(), "没说清楚往哪走，不算花时间");
    }

    @Test
    void movedEntityShowsUpInLook() {
        Session session = new Session();
        Entity player = session.player();

        session.execute("move 南");

        List<String> lines = session.execute("look");
        assertTrue(lines.get(0).contains("(3,5)"), lines.toString());
    }
}
