package com.textrpg;

import com.textrpg.app.Session;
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
    void containerInHandIsNotMistakenForBag() {
        Session session = new Session();
        com.textrpg.core.model.world.World world = session.world();
        com.textrpg.core.component.Entity space =
                world.locationOf(session.player()).orElseThrow();
        world.move(session.player(), space, new com.textrpg.core.component.Cell(4, 10));

        session.execute("take 木箱");

        Map<String, Object> view = Viewport.build(
                session.world(), session.player(), session.commandDefs(),
                session.statuses(), session.symbols());

        java.util.List<Map<String, Object>> hand = list(view, "hand");
        assertTrue(hand.stream().anyMatch(item -> ((String) item.get("name")).startsWith("木箱")),
                "拿在手里的箱子要出现在手上：" + hand);
        assertTrue(list(view, "bag").isEmpty(), "箱子不是背包，背包里不该出现它的内容物");
    }

    @Test
    void playerPanelShowsHpAndStatuses() {
        Session session = new Session();
        session.player().setAttr("wet", true);
        session.player().setAttr("wet_until", session.world().now() + 120);

        Map<String, Object> view = Viewport.build(
                session.world(), session.player(), session.commandDefs(),
                session.statuses(), session.symbols());

        Map<?, ?> player = (Map<?, ?>) view.get("player");
        assertEquals(20.0, ((Number) player.get("hp")).doubleValue(), 1e-9);
        assertEquals(20.0, ((Number) player.get("hpMax")).doubleValue(), 1e-9,
                "玩家面板的上限要读 max_hp，血条才不会永远满格");

        List<Map<String, Object>> statuses = (List<Map<String, Object>>) player.get("statuses");
        assertTrue(statuses.stream().anyMatch(s -> "潮湿".equals(s.get("label"))),
                "状态要能显示：" + statuses);
        assertTrue(statuses.stream().anyMatch(s -> ((Number) s.get("remaining")).longValue() > 0),
                "限时状态要带剩余秒数");
    }

    @Test
    void viewDescribesSpaceAndGrid() {
        Session session = new Session();
        Map<String, Object> view = Viewport.build(
                session.world(), session.player(), session.commandDefs(),
                session.statuses(), session.symbols());

        assertTrue(((String) view.get("space")).startsWith("空地"), "空间名带 id 后缀");
        assertEquals(50, view.get("width"));
        assertEquals(50, view.get("height"));
        assertEquals(1, view.get("sight"), "3×3 可交互");
        assertEquals(6, view.get("view"), "13×13 可视");
        assertEquals(13, view.get("viewWidth"), "相机窗口固定 13 格");
        assertEquals(13, view.get("viewHeight"));

        Map<?, ?> actor = (Map<?, ?>) view.get("actor");
        assertEquals(3, actor.get("x"));
        assertEquals(4, actor.get("y"));
    }

    @Test
    void entitiesCarryPositionAndSummary() {
        Session session = new Session();
        Map<String, Object> view = Viewport.build(
                session.world(), session.player(), session.commandDefs(),
                session.statuses(), session.symbols());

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
                session.world(), session.player(), session.commandDefs(),
                session.statuses(), session.symbols());

        assertEquals(1, list(view, "hand").size(), "手上只有一件");
        assertTrue(((String) list(view, "hand").get(0).get("name")).startsWith("木棍"));

        assertEquals(1, list(view, "bag").size(), "背包里只有一件");
        assertTrue(((String) list(view, "bag").get(0).get("name")).startsWith("匕首"));
    }

    @Test
    void commandsComeFromTheCatalog() {
        Session session = new Session();
        Map<String, Object> view = Viewport.build(
                session.world(), session.player(), session.commandDefs(),
                session.statuses(), session.symbols());

        List<Map<String, Object>> commands = list(view, "commands");

        assertTrue(commands.stream().anyMatch(c -> "attack <creature> [with <item>]".equals(c.get("usage"))),
                commands.toString());
        assertTrue(commands.stream().anyMatch(c -> "attack".equals(c.get("key"))
                        && "攻击".equals(c.get("label"))),
                "命令图鉴要带中文名：" + commands);
    }

    @Test
    void cellPreviewShowsContentsWithinSight() {
        Session session = new Session();

        Map<String, Object> near = Viewport.cell(session.world(), session.player(), 4, 4, session.statuses(), session.symbols());

        assertEquals(true, near.get("visible"));
        assertEquals(1.0, near.get("distance"));
        assertEquals(1, list(near, "entities").size(), "哥布林在 (4,4)");
    }

    @Test
    void cellPreviewHidesContentsBeyondSight() {
        Session session = new Session();

        // 史莱姆 (6,6)，玩家 (3,4)，距离 3 —— 在 9×9 可视范围内
        Map<String, Object> edge = Viewport.cell(session.world(), session.player(), 6, 6, session.statuses(), session.symbols());
        assertEquals(true, edge.get("visible"));
        assertEquals(false, edge.get("interactive"), "看得见但够不着");

        // (7,1) 距离 4，在 13×13 内
        Map<String, Object> corner = Viewport.cell(session.world(), session.player(), 7, 1, session.statuses(), session.symbols());
        assertEquals(true, corner.get("visible"));

        // (10,4) 距离 7，超出 13×13 可视范围
        Map<String, Object> far = Viewport.cell(session.world(), session.player(), 10, 4, session.statuses(), session.symbols());
        assertEquals(false, far.get("visible"));
        assertTrue(list(far, "entities").isEmpty(), "可视范围外不返回内容");
    }
}
