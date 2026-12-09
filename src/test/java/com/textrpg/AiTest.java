package com.textrpg;

import com.textrpg.component.Entity;
import com.textrpg.game.Session;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * AI 行动队列：玩家做事的时候，别的生物也在动。
 * <p>
 * 只测"决策 + 效果共用规则"这条主线：哥布林贴脸时会打人。
 * 游荡是随机的，只验证它始终落在网格内。
 */
class AiTest {

    private static Entity byName(Session session, String name) {
        return session.world().findByName(name).get(0);
    }

    @Test
    void npcsActWhileThePlayerWaits() {
        Session session = new Session(true);
        double before = session.player().attr("hp", 0.0);

        session.execute("wait");   // 60 秒，哥布林每 5 秒行动一次

        double after = session.player().attr("hp", 0.0);
        assertTrue(after < before, "哥布林贴脸，应当打中玩家：" + before + " → " + after);
    }

    @Test
    void damageComesFromTheSameRuleAsThePlayer() {
        Session session = new Session(true);
        session.execute("wait");

        // 哥布林力量 4、玩家防御 0 → 每击 4 点；60 秒内行动 12 次
        double expected = 20.0 - 4.0 * 12;
        assertEquals(expected, session.player().attr("hp", 0.0), 1e-9);
    }

    @Test
    void aiIsOffByDefault() {
        Session session = new Session();
        double before = session.player().attr("hp", 0.0);

        session.execute("wait");

        assertEquals(before, session.player().attr("hp", 0.0), "默认会话不让 NPC 行动");
    }

    @Test
    void wanderingStaysInsideTheGrid() {
        Session session = new Session(true);
        // 先把会打人的哥布林移走，只看史莱姆乱走
        session.world().destroyEntity(byName(session, "哥布林"));

        for (int i = 0; i < 20; i++) {
            session.execute("wait");
        }

        Entity slime = byName(session, "史莱姆");
        var cell = session.world().cellOf(slime).orElseThrow();
        assertTrue(cell.x() >= 0 && cell.x() < 8 && cell.y() >= 0 && cell.y() < 8,
                "游荡不能走出网格：" + cell);
    }

    @Test
    void aiOnlyActsWhenTimeAdvances() {
        Session session = new Session(true);
        double before = session.player().attr("hp", 0.0);

        session.execute("look");   // 0 秒

        assertEquals(before, session.player().attr("hp", 0.0), "不花时间的动作不会触发 NPC 行动");
    }
}
