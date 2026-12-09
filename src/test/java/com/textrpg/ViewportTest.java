package com.textrpg;

import com.textrpg.game.Session;
import com.textrpg.web.Viewport;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 前端视窗的数据契约。
 * <p>
 * 这里断言的是"前端拿到的结构"，不是渲染效果 —— 渲染坏了是 CSS 的事，
 * 但结构错了前端就没法画。
 */
class ViewportTest {

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> list(Map<String, Object> view, String key) {
        return (List<Map<String, Object>>) view.get(key);
    }

    @Test
    void viewDescribesSpaceAndGrid() {
        Session session = new Session();
        Map<String, Object> view = Viewport.build(
                session.world(), session.player(), session.commands(), session.statuses());

        assertTrue(((String) view.get("space")).startsWith("空地"), "空间名带 id 后缀");
        assertEquals(8, view.get("width"));
        assertEquals(8, view.get("height"));
        assertEquals(3, view.get("sight"));

        Map<?, ?> actor = (Map<?, ?>) view.get("actor");
        assertEquals(3, actor.get("x"));
        assertEquals(4, actor.get("y"));
    }

    @Test
    void entitiesCarryPositionAndSummary() {
        Session session = new Session();
        Map<String, Object> view = Viewport.build(
                session.world(), session.player(), session.commands(), session.statuses());

        List<Map<String, Object>> entities = list(view, "entities");
        assertTrue(entities.size() >= 4, "空地里有哥布林、史莱姆、木棍、匕首");

        Map<String, Object> goblin = entities.stream()
                .filter(e -> ((String) e.get("name")).startsWith("哥布林"))
                .findFirst().orElseThrow();
        assertEquals("creature", goblin.get("kind"));
        assertEquals(4, goblin.get("x"));
        assertEquals(1.0, goblin.get("distance"));
        assertTrue(((String) goblin.get("summary")).contains("生命"));
    }

    @Test
    void handAndBagAreSeparateLists() {
        Session session = new Session();
        session.execute("take 木棍");
        session.execute("take 匕首");
        session.execute("stow 匕首");

        Map<String, Object> view = Viewport.build(
                session.world(), session.player(), session.commands(), session.statuses());

        assertEquals(1, list(view, "hand").size(), "手上只有一件");
        assertTrue(((String) list(view, "hand").get(0).get("name")).startsWith("木棍"));

        assertEquals(1, list(view, "bag").size(), "背包里只有一件");
        assertTrue(((String) list(view, "bag").get(0).get("name")).startsWith("匕首"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void commandsComeFromTheCatalog() {
        Session session = new Session();
        Map<String, Object> view = Viewport.build(
                session.world(), session.player(), session.commands(), session.statuses());

        List<String> commands = (List<String>) view.get("commands");
        assertTrue(commands.contains("attack [物品] <目标>"), commands.toString());
        assertTrue(commands.contains("stow <目标>"), commands.toString());
    }

    @Test
    void cellPreviewShowsContentsWithinSight() {
        Session session = new Session();

        Map<String, Object> near = Viewport.cell(session.world(), session.player(), 4, 4, session.statuses());

        assertEquals(true, near.get("visible"));
        assertEquals(1.0, near.get("distance"));
        assertEquals(1, list(near, "entities").size(), "哥布林在 (4,4)");
    }

    @Test
    void cellPreviewHidesContentsBeyondSight() {
        Session session = new Session();

        // 史莱姆 (6,6)，玩家 (3,4)，距离 3 = 视距，仍在可见范围
        Map<String, Object> edge = Viewport.cell(session.world(), session.player(), 6, 6, session.statuses());
        assertEquals(true, edge.get("visible"));

        // 距离 4 超出视距
        Map<String, Object> far = Viewport.cell(session.world(), session.player(), 7, 0, session.statuses());
        assertEquals(false, far.get("visible"));
        assertTrue(list(far, "entities").isEmpty(), "视距外不返回内容");
    }
}
