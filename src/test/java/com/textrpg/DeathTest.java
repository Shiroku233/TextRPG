package com.textrpg;

import com.textrpg.core.component.Cell;
import com.textrpg.core.component.Entity;
import com.textrpg.app.Session;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 死亡：尸体化、改名、限时湮灭，以及玩家在重生点复活。
 */
class DeathTest {

    private static Entity byName(Session session, String name) {
        return session.world().findByName(name).get(0);
    }

    private static void killGoblin(Session session) {
        // 哥布林 10 血，玩家每击 4 点，三下打死
        session.execute("attack 哥布林");
        session.execute("attack 哥布林");
        session.execute("attack 哥布林");
    }

    @Test
    void deadCreatureIsRenamedToACorpse() {
        Session session = new Session();
        killGoblin(session);

        Entity corpse = session.world().findByName("哥布林（尸体）").get(0);

        assertEquals(Boolean.TRUE, corpse.attr("dead"));
        assertEquals(0.0, corpse.attr("hp", 0.0), 1e-9);
        assertTrue(corpse.name().startsWith("哥布林（尸体）#"), corpse.name());
    }

    @Test
    void deathIsNarrated() {
        Session session = new Session();

        session.execute("attack 哥布林");
        session.execute("attack 哥布林");
        List<String> killing = session.execute("attack 哥布林");

        assertTrue(killing.stream().anyMatch(l -> l.contains("倒下了")), killing.toString());
    }

    @Test
    void corpsesAreNotAttackedAgain() {
        Session session = new Session();
        killGoblin(session);

        List<String> lines = session.execute("attack 哥布林（尸体）");

        assertEquals(List.of("[提示] 条件不满足"), lines, "尸体不再挨打，血量不会继续掉");
        assertEquals(0.0, byName(session, "哥布林（尸体）").attr("hp", 0.0), 1e-9);
    }

    @Test
    void corpseGetsADecayDeadline() {
        Session session = new Session();
        killGoblin(session);

        Entity corpse = byName(session, "哥布林（尸体）");

        assertEquals(Boolean.TRUE, corpse.attr("corpse"));
        long now = session.world().now();
        long left = (long) corpse.attr("corpse_until", 0.0).doubleValue() - now;
        // 死亡发生在最后一击结算时，所以剩余时间略少于 3600
        assertTrue(left <= 3600 && left > 3590, "剩余约一小时：" + left);
    }

    @Test
    void corpseVanishesAfterAnHour() {
        Session session = new Session();
        killGoblin(session);
        assertTrue(session.world().findByName("哥布林（尸体）").size() == 1);

        for (int i = 0; i < 60; i++) {
            session.execute("wait");      // 60 × 60 = 3600 秒
        }

        assertTrue(session.world().findByName("哥布林（尸体）").isEmpty(),
                "3600 秒后尸体应当被清掉");
    }

    @Test
    void corpsesDoNotActAndAreNotTargeted() {
        Session session = new Session(true);
        // 先把玩家血量抬高，避免测试过程中被反复打死
        session.world().setEntityAttr(session.player(), "hp", 200.0);
        session.world().setEntityAttr(session.player(), "max_hp", 200.0);
        killGoblin(session);

        double before = session.player().attr("hp", 0.0);
        session.execute("wait");      // 60 秒：活着的哥布林本来会连打 12 下

        assertEquals(before, session.player().attr("hp", 0.0), "尸体不会再攻击");
    }

    @Test
    void playerRespawnsAtTheShrine() {
        Session session = new Session(true);

        // 把血量压低，一次挨打就会倒下
        session.world().setEntityAttr(session.player(), "hp", 1.0);
        session.execute("wait");
        session.execute("wait");

        assertFalse(session.player().hasAttr("dead"), "复活后不该还带着 dead 标记");
        assertTrue(session.player().attr("hp", 0.0) > 0, "复活后是活的");

        Entity shrine = byName(session, "重生石");
        Cell shrineCell = session.world().cellOf(shrine).orElseThrow();
        Cell playerCell = session.world().cellOf(session.player()).orElseThrow();
        assertEquals(shrineCell, playerCell, "在重生石旁醒来");
    }

    @Test
    void lookMarksACorpse() {
        Session session = new Session();
        killGoblin(session);

        List<String> lines = session.execute("look 哥布林（尸体）");

        assertTrue(lines.stream().anyMatch(l -> l.contains("已经倒下了")), lines.toString());
    }
}
