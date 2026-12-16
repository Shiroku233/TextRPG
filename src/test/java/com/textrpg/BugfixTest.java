package com.textrpg;

import com.textrpg.app.Session;
import com.textrpg.core.component.Cell;
import com.textrpg.core.component.Change;
import com.textrpg.core.component.Entity;
import com.textrpg.core.component.Intent;
import com.textrpg.core.content.catalog.AiCatalog;
import com.textrpg.core.content.load.TemplateLoader;
import com.textrpg.core.engine.AiDirector;
import com.textrpg.core.engine.HandleResult;
import com.textrpg.core.engine.RuleEngine;
import com.textrpg.core.model.rule.RuleLoader;
import com.textrpg.core.model.world.World;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 一轮 bug 修复的回归测试。
 */
class BugfixTest {

    @Test
    void ordinaryAiCanSeeCreaturesInTerrainSlots() {
        World world = new World();
        Entity room = world.createEntity("房间", "place/room");
        room.setAttr("grid_width", 8);
        room.setAttr("grid_height", 8);

        Entity grass = world.createEntity("草", "terrain/grass");
        grass.setAttr("terrain", true);
        grass.setAttr("passable", true);
        grass.setAttr("enter_slot", "草丛");
        world.move(grass, room, new Cell(3, 3));

        Entity player = world.createEntity("玩家", "player");
        player.setAttr("hp", 20);
        player.setAttr("faction", "human");
        world.move(player, room, new Cell(3, 3));   // 自动进草丛槽

        Entity goblin = world.createEntity("哥布林", "goblin");
        goblin.setAttr("hp", 10);
        goblin.setAttr("strength", 4);
        goblin.setAttr("faction", "monster");
        goblin.setAttr("sight_range", 3);
        world.move(goblin, room, new Cell(4, 3));

        AiDirector director = new AiDirector(AiCatalog.load("/content/template/ai.yaml"),
                TemplateLoader.load().capabilities(), new Random(1));

        Intent intent = director.decide(world, goblin).orElseThrow();

        assertEquals("attack", intent.action(), "草丛里的玩家也必须被看见");
        assertEquals(player, intent.target());
    }

    @Test
    void renameRequiresReach() {
        Session session = new Session(false);
        Entity far = session.world().findByName("老树").get(0);
        String before = far.name();

        List<String> lines = session.execute("rename " + far.name() + " to 远处树");

        assertTrue(lines.get(0).contains("太远了"), lines.toString());
        assertEquals(before, far.name(), "够不着的目标不能被改名");
    }

    @Test
    void oldTwoTokenItemTargetSyntaxIsRejected() {
        List<String> lines = new Session(false).execute("attack 匕首 哥布林");

        assertEquals(List.of("[提示] 用法: attack <creature> [with <item>]"), lines);
    }

    @Test
    void renamingCannotUseTheDashDelimiter() {
        Session session = new Session(false);
        Entity stick = session.world().findByName("木棍").get(0);
        String before = stick.name();

        List<String> lines = session.execute("rename 木棍 to 新-名字");

        assertTrue(lines.get(0).contains("名字里不能有 -"), lines.toString());
        assertEquals(before, stick.name());
    }

    @Test
    void chopWithOnlyTheToolSaysHowToUseIt() {
        Session session = new Session(false);
        Entity axe = session.world().findByName("斧头").get(0);
        session.world().move(axe, session.player());
        long before = session.world().now();

        List<String> lines = session.execute("chop with 斧头");

        assertTrue(lines.get(0).contains("用法: chop <entity> [with <item>]"), lines.toString());
        assertEquals(before, session.world().now(), "用法错误不耗时间");
    }

    @Test
    void chopSomethingThatIsNotATreeExplainsThat() {
        Session session = new Session(false);
        Entity axe = session.world().findByName("斧头").get(0);
        session.world().move(axe, session.player());

        List<String> lines = session.execute("chop 哥布林 with 斧头");

        assertTrue(lines.stream().anyMatch(l -> l.contains("目标不是树")), lines.toString());
    }

    @Test
    void chopRequiresAdjacency() {
        Session session = new Session(false);
        World world = session.world();
        Entity space = world.locationOf(session.player()).orElseThrow();
        world.move(session.player(), space, new Cell(5, 6));
        session.execute("take 斧头");

        Entity tree = world.findByPrototype("terrain/tree").stream()
                .filter(t -> world.distance(session.player(), t) > 1)
                .findFirst().orElseThrow();
        double before = tree.attr("chop_hp", 0.0);

        List<String> lines = session.execute("chop " + tree.name() + " with 斧头");

        assertEquals(List.of("[提示] 条件不满足"), lines);
        assertEquals(before, tree.attr("chop_hp", 0.0), 1e-9, "远处的树不该被砍到");
    }

    @Test
    void itemsInsideAContainerCannotBeBrokenOrIgnited() {
        Session session = new Session(false);
        session.execute("bag 木棍");
        session.execute("bag 匕首");

        assertEquals(List.of("[提示] 条件不满足"), session.execute("ignite 木棍"));
        assertEquals(List.of("[提示] 条件不满足"), session.execute("break 匕首"));
    }

    @Test
    void aBrokenBottleCannotBeSmashedAgain() {
        Session session = new Session(false);
        session.execute("smash 玻璃瓶");
        long shards = session.world().findByPrototype("item/shard").size();

        List<String> lines = session.execute("smash 玻璃瓶");

        assertEquals(List.of("[提示] 条件不满足"), lines);
        assertEquals(shards, session.world().findByPrototype("item/shard").size(),
                "同一个瓶子不能反复产碎片");
    }

    @Test
    void respawnClearsNegativeStatuses() {
        Session session = new Session(false);
        Entity player = session.player();
        long now = session.world().now();
        player.setAttr("burning", true);
        player.setAttr("burning_until", (double) (now + 600));
        player.setAttr("wet", true);
        player.setAttr("wet_until", (double) (now + 600));
        player.setAttr("drowning", true);
        player.setAttr("drowning_until", (double) (now + 120));
        player.setAttr("hp", 0.0);

        session.execute("wait");

        assertFalse(player.hasAttr("burning"), "复活不该继续燃烧：" + player.attrs());
        assertFalse(player.hasAttr("wet"));
        assertFalse(player.hasAttr("drowning"));
        assertTrue(player.attr("hp", 0.0) > 0);
    }

    @Test
    void alertWolfThatLosesItsMemoryRecoversScentAttraction() {
        Session session = new Session(false);
        Entity wolf = session.world().findByName("狼").get(0);
        wolf.setAttr("alert", true);
        wolf.setAttr("scent_attracted", false);
        wolf.setAttr("prey_id", session.player().id());
        wolf.setAttr("alert_x", 18.0);
        wolf.setAttr("alert_y", 10.0);

        session.player().setAttr("hp", 0.0);
        session.execute("wait");

        assertFalse(wolf.hasAttr("alert"));
        assertFalse(wolf.hasAttr("prey_id"));
        assertEquals(Boolean.TRUE, wolf.attr("scent_attracted"),
                "警惕结束后必须恢复被气味吸引：" + wolf.attrs());
    }

    @Test
    void extinguishDoesNotReachFromAFar() {
        Session session = new Session(false);
        session.execute("ignite 木棍");
        Entity torch = session.world().findByName("火把").get(0);

        session.execute("move 西");
        session.execute("move 西");

        List<String> lines = session.execute("extinguish 火把");

        assertEquals(List.of("[提示] 条件不满足"), lines);
        assertTrue(torch.hasAttr("burning"), "远处的火不能被隔空熄灭");
        assertTrue(torch.hasAttr("fire_power"), "材料规则也不能隔空改掉火势");
        assertTrue(torch.name().startsWith("火把"), torch.name());
    }

    @Test
    void burningThrowCannotReachIntoATreeHollow() {
        World world = new World();
        Entity room = world.createEntity("房间", "place/room");
        room.setAttr("grid_width", 8);
        room.setAttr("grid_height", 8);

        Entity tree = world.createEntity("老树", "terrain/tree");
        tree.setAttr("terrain", true);
        tree.setAttr("passable", true);
        world.move(tree, room, new Cell(3, 3));

        Entity player = world.createEntity("玩家", "player");
        player.setAttr("hp", 20);
        world.move(player, world.slotOf(tree, "树洞"));

        Entity stick = world.createEntity("木棍", "item/stick");
        stick.setAttr("mass", 0.3);
        stick.setAttr("burning", true);
        world.move(stick, player);

        Entity goblin = world.createEntity("哥布林", "goblin");
        goblin.setAttr("hp", 10);
        world.move(goblin, room, new Cell(4, 3));

        RuleEngine engine = new RuleEngine(RuleLoader.loadSet("/rules/index.yaml"),
                TemplateLoader.load().capabilities(), 1L);
        HandleResult result = engine.handle(world, new Intent(player, stick, "throw", goblin));

        assertTrue(result.status() != HandleResult.Status.OK
                        || result.changes().stream().noneMatch(c ->
                                c instanceof Change.StatusAdd s && "burning".equals(s.status())
                                        && s.target() == goblin),
                "树洞里扔出的火不能点燃目标：" + result.changes());
    }
}
