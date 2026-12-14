package com.textrpg;

import com.textrpg.app.Session;
import com.textrpg.web.Viewport;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 开发者模式：dev 命令赋予 dev_mode；inspect 需要它。 */
class DevModeTest {

    @Test
    void inspectWithoutDeveloperModeIsRejected() {
        Session session = new Session(false);

        List<String> lines = session.execute("inspect 鹿");

        assertEquals(List.of("[提示] 条件不满足"), lines);
        assertFalse(session.player().hasAttr("dev_mode"));
    }

    @Test
    void devEnablesInspectAndIsIdempotent() {
        Session session = new Session(false);

        List<String> first = session.execute("dev");
        assertTrue(session.player().hasAttr("dev_mode"));
        assertTrue(first.stream().anyMatch(l -> l.contains("开发者模式已开启")), first.toString());

        List<String> inspect = session.execute("inspect 鹿");
        assertTrue(inspect.stream().anyMatch(l -> l.contains("鹿")), inspect.toString());

        List<String> again = session.execute("dev");
        assertTrue(again.stream().anyMatch(l -> l.contains("已经开启")), again.toString());
    }

    @Test
    void developerModeSurvivesSaveAndLoad(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) {
        Session session = new Session(false);
        session.execute("dev");
        var saves = new com.textrpg.app.SaveService(dir.resolve("slot1.json"));
        saves.save(session);

        Session loaded = new Session(false);
        saves.load(loaded);

        assertTrue(loaded.player().hasAttr("dev_mode"));
        List<String> inspect = loaded.execute("inspect 鹿");
        assertTrue(inspect.stream().anyMatch(l -> l.contains("鹿")), inspect.toString());
    }

    @Test
    void developerModeHasNoCountdownInThePanel() {
        Session session = new Session(false);
        session.execute("dev");

        Map<String, Object> view = Viewport.build(
                session.world(), session.player(), session.commandDefs(),
                session.statuses(), session.symbols(), session.goalStates());

        @SuppressWarnings("unchecked")
        Map<?, ?> player = (Map<?, ?>) view.get("player");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> statuses = (List<Map<String, Object>>) player.get("statuses");
        Map<String, Object> status = statuses.stream()
                .filter(s -> "dev_mode".equals(s.get("key")))
                .findFirst().orElseThrow();
        assertEquals("开发者模式", status.get("label"));
        assertEquals(-1L, ((Number) status.get("remaining")).longValue(),
                "永久状态不显示倒计时");
    }
}
