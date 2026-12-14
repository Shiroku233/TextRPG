package com.textrpg;

import com.textrpg.app.Session;
import com.textrpg.core.component.Entity;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * look 与 inspect：逻辑完全一样，只有距离限制不同；inspect 需要开发者模式。
 */
class InspectTest {

    private static Session devSession() {
        Session session = new Session(false);
        session.execute("dev");
        return session;
    }

    @Test
    void lookIsLimitedByViewDistance() {
        Session session = devSession();

        List<String> far = session.execute("look 鹿");
        assertTrue(far.stream().anyMatch(l -> l.contains("太远")),
                "12 格外的鹿不该被 look 看到：" + far);

        List<String> ok = session.execute("inspect 鹿");
        assertTrue(ok.stream().anyMatch(l -> l.contains("鹿")),
                "inspect 不受距离限制：" + ok);
    }

    @Test
    void lookShowsTheHuntingTarget() {
        Session session = devSession();
        Entity wolf = session.world().findByName("狼").get(0);
        wolf.setAttr("hunting", true);
        wolf.setAttr("prey_id", session.player().id());

        List<String> lines = session.execute("inspect " + wolf.name());

        assertTrue(lines.stream().anyMatch(l -> l.contains("狩猎目标")
                        && l.contains("玩家")),
                "应当显示狼在追谁：" + lines);
    }

    @Test
    void inspectNeedsATarget() {
        Session session = devSession();

        List<String> lines = session.execute("inspect");

        assertTrue(lines.stream().anyMatch(l -> l.contains("inspect")),
                "应当提示用法：" + lines);
    }
}
