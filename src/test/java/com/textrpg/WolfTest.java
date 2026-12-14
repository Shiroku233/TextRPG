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
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * S4：气味与狼群。
 * <p>
 * 三条契约：气味是格子上的短命实体；狼闻到后锁定猎物 300 秒；失去兴趣后远离、超过 10 格恢复。
 */
class WolfTest {

    private static long scents(World world) {
        return world.getAllEntity().stream()
                .filter(e -> "scent".equals(e.prototype()))
                .count();
    }

    private static Entity dropFish(Session session) {
        Entity fish = session.world().createEntity("烤鱼", "item/cooked_fish");
        fish.setAttr("mass", 0.25);
        fish.setAttr("smell", 1);
        session.world().move(fish, session.player());
        session.execute("drop 烤鱼");
        return fish;
    }

    @Test
    void smellyItemOnGroundCreatesScent() {
        Session session = new Session(false);
        Entity fish = dropFish(session);
        Cell cell = session.world().cellOf(fish).orElseThrow();

        assertEquals(1, scents(session.world()), "应当生成一个气味实体");
        assertTrue(session.world().findByName("气味").stream()
                        .anyMatch(e -> cell.equals(session.world().cellOf(e).orElse(null))),
                "气味应当落在鱼所在的格子");
        assertTrue(session.execute("look").stream().anyMatch(l -> l.contains("气味")),
                "气味是可见的");
        assertTrue(session.execute("take 气味").stream().anyMatch(l -> l.contains("提示")),
                "气味不可拾取");
    }

    @Test
    void eachCellKeepsItsOwnScentAndTheyExpire() {
        Session session = new Session(false);
        World world = session.world();
        dropFish(session);

        session.execute("take 烤鱼");
        Entity space = world.locationOf(session.player()).orElseThrow();
        world.move(session.player(), space, new Cell(6, 4));
        session.execute("drop 烤鱼");

        assertEquals(2, scents(world), "不同格子各自留一个气味");

        session.execute("take 烤鱼");   // 不再有源
        for (int i = 0; i < 2; i++) session.execute("wait");   // 120 秒

        assertEquals(0, scents(world), "气味应当在 100 秒后消散");
    }

    // ---------------- AI 目标解析 ----------------

    private static World room() {
        World world = new World();
        Entity room = world.createEntity("房间", "place/room");
        room.setAttr("grid_width", 12);
        room.setAttr("grid_height", 12);
        return world;
    }

    private static Entity put(World world, String name, String prototype, int x, int y) {
        Entity e = world.createEntity(name, prototype);
        world.move(e, world.findByName("房间").get(0), new Cell(x, y));
        return e;
    }

    private static Entity scentAt(World world, int x, int y) {
        Entity scent = put(world, "气味", "scent", x, y);
        scent.setAttr("scent", true);
        return scent;
    }

    private static Entity wolf(World world, int x, int y) {
        Entity wolf = put(world, "狼", "wolf", x, y);
        wolf.setAttr("hp", 8);
        wolf.setAttr("faction", "monster");
        wolf.setAttr("speed", 4);
        wolf.setAttr("sight_range", 5);
        wolf.setAttr("smell_radius", 10);
        wolf.setAttr("scent_attracted", true);
        return wolf;
    }

    private static AiDirector director() {
        return new AiDirector(AiCatalog.load("/content/template/ai.yaml"),
                TemplateLoader.load().capabilities(), new Random(1));
    }

    @Test
    void smellPicksNearestCreatureToScentAndExcludesWolves() {
        World world = room();
        scentAt(world, 5, 5);
        Entity hunter = wolf(world, 1, 5);
        wolf(world, 5, 6);                       // 同类，离气味更近也要排除
        Entity player = put(world, "玩家", "player", 5, 4);
        player.setAttr("hp", 20);
        player.setAttr("faction", "human");

        AiDirector director = director();
        director.register(world);

        Intent intent = director.decide(world, hunter).orElseThrow();

        assertEquals("hunt", intent.action());
        assertEquals(player, intent.target(), "气味旁边最近的非同类生物应当成为猎物");
    }

    @Test
    void huntingLocksOntoTheChosenPrey() {
        World world = room();
        Entity player = put(world, "玩家", "player", 2, 5);
        player.setAttr("hp", 20);
        Entity goblin = put(world, "哥布林", "goblin", 1, 6);
        goblin.setAttr("hp", 10);
        goblin.setAttr("faction", "monster");

        Entity hunter = wolf(world, 1, 5);
        hunter.setAttr("hunting", true);
        hunter.setAttr("hunting_until", 300);
        hunter.setAttr("prey_id", player.id());

        Intent intent = director().decide(world, hunter).orElseThrow();

        assertEquals("attack", intent.action());
        assertEquals(player, intent.target(), "应当咬定锁定时的猎物");
    }

    // ---------------- 规则状态机 ----------------

    private static RuleEngine engine() {
        return new RuleEngine(RuleLoader.load("/rules/wolf.yaml"),
                TemplateLoader.load().capabilities(), 1L);
    }

    @Test
    void huntStartLocksPreyAndStartsTheClock() {
        World world = room();
        Entity hunter = wolf(world, 1, 5);
        Entity prey = put(world, "玩家", "player", 5, 5);
        prey.setAttr("hp", 20);

        HandleResult result = engine().handle(world,
                new Intent(hunter, null, "hunt", prey));

        assertTrue(result.changes().stream().anyMatch(c ->
                        c instanceof Change.SetAttr s && "prey_id".equals(s.key())
                                && ((Number) s.value()).intValue() == prey.id()),
                "要记下猎物 id：" + result.changes());
        assertTrue(result.changes().stream().anyMatch(c ->
                        c instanceof Change.StatusAdd s && "hunting".equals(s.status())
                                && s.seconds() == 300),
                "要挂 300 秒狩猎：" + result.changes());
    }

    @Test
    void huntingExpiryEndsTheHunt() {
        World world = room();
        Entity hunter = wolf(world, 1, 5);
        hunter.setAttr("hunting", true);
        hunter.setAttr("prey_id", 999);

        HandleResult result = engine().handle(world,
                new Intent(hunter, null, "end_hunt", hunter));

        assertTrue(result.changes().stream().anyMatch(c ->
                        c instanceof Change.StatusRemove s && "hunting".equals(s.status())),
                result.changes().toString());
        assertTrue(result.changes().stream().anyMatch(c ->
                        c instanceof Change.RemoveAttr r && "prey_id".equals(r.key())),
                result.changes().toString());
        assertTrue(result.changes().stream().anyMatch(c ->
                        c instanceof Change.SetAttr s && "scent_attracted".equals(s.key())),
                "到期后要恢复被气味吸引：" + result.changes());
    }

    @Test
    void losingThePreyEntersAlertAndKeepsTheMemory() {
        World world = room();
        Entity hunter = wolf(world, 0, 0);
        hunter.setAttr("hunting", true);
        hunter.setAttr("prey_id", 999);

        HandleResult result = engine().handle(world,
                new Intent(hunter, null, "alert", null));

        assertTrue(result.changes().stream().anyMatch(c ->
                        c instanceof Change.StatusAdd s && "alert".equals(s.status())
                                && s.seconds() == 300),
                result.changes().toString());
        assertTrue(result.changes().stream().anyMatch(c ->
                        c instanceof Change.StatusRemove s && "hunting".equals(s.status())),
                result.changes().toString());
        assertTrue(result.changes().stream().anyMatch(c ->
                        c instanceof Change.SetAttr s && "scent_attracted".equals(s.key())
                                && Boolean.FALSE.equals(s.value())),
                "警惕时要关闭被气味吸引：" + result.changes());
    }

    @Test
    void chaseWalksAroundWallsInsteadOfGettingStuck() {
        World world = room();
        Entity wall = world.createEntity("墙", "terrain/wall");
        wall.setAttr("terrain", true);
        wall.setAttr("passable", false);
        world.move(wall, world.findByName("房间").get(0), new Cell(1, 0));

        Entity hunter = wolf(world, 0, 0);
        hunter.setAttr("hunting", true);
        Entity prey = put(world, "玩家", "player", 4, 0);
        prey.setAttr("hp", 20);
        hunter.setAttr("prey_id", prey.id());

        HandleResult result = engine().handle(world,
                new Intent(hunter, null, "chase", prey));

        Change.Move move = result.changes().stream()
                .filter(c -> c instanceof Change.Move)
                .map(c -> (Change.Move) c)
                .findFirst().orElseThrow();

        assertTrue(!(move.cell().x() == 1 && move.cell().y() == 0),
                "不能直直撞墙，应当绕开：" + move.cell());
        assertTrue(move.cell().y() != 0 || move.cell().x() > 1,
                "应当往旁边绕：" + move.cell());
    }

    @Test
    void deadWolfLosesItsHuntState() {
        Session session = new Session(true);
        Entity wolf = session.world().findByName("狼").get(0);
        wolf.setAttr("hunting", true);
        wolf.setAttr("prey_id", session.player().id());
        wolf.setAttr("hp", 0);

        session.execute("wait");

        assertTrue(!wolf.hasAttr("hunting"), "尸体不该还挂着狩猎");
        assertTrue(!wolf.hasAttr("prey_id"), "锁定也要清掉");
    }

    @Test
    void cookingSmellAppearsOnlyAfterTheActionCompletes() {
        Session session = new Session(true);
        World world = session.world();
        Entity space = world.locationOf(session.player()).orElseThrow();

        Entity wolf = world.findByName("狼").get(0);
        world.move(wolf, space, new Cell(4, 4));
        session.player().setAttr("hp", 1000);   // 别在测试中途被打死，否则会转警惕

        Entity fire = world.createEntity("柴火", "item/firewood");
        fire.setAttr("mass", 1.0);
        fire.setAttr("burning", true);
        fire.setAttr("fire_power", 3);
        world.move(fire, space, new Cell(3, 3));

        Entity fish = world.createEntity("鱼", "item/fish");
        fish.setAttr("mass", 0.3);
        fish.setAttr("raw", true);
        fish.setAttr("cook_to", "item/cooked_fish");
        world.move(fish, session.player());

        session.execute("cook " + fish.name());

        assertEquals(1, scents(world), "烹饪完成后才有气味");
        assertTrue(!wolf.hasAttr("hunting"), "狼不能在烹饪途中就开始狩猎");

        session.execute("wait");

        assertTrue(wolf.hasAttr("hunting"), "闻到气味后才开始狩猎");
    }

    @Test
    void deathClearsHuntersOfThatPrey() {
        // AI 关掉：只验证死亡瞬间的狩猎转移，不让哥布林在 60 秒里随机把玩家再杀一次
        Session session = new Session(false);
        Entity wolf = session.world().findByName("狼").get(0);
        wolf.setAttr("hunting", true);
        wolf.setAttr("prey_id", session.player().id());

        session.player().setAttr("hp", 0);
        session.execute("wait");

        assertTrue(!wolf.hasAttr("hunting"), "猎物死了，狩猎应当立刻结束");
        assertTrue(wolf.hasAttr("alert"), "应当转入警惕：" + wolf.attrs());
        assertTrue(wolf.hasAttr("prey_id"), "警惕期间要记得原来的猎物");
        assertEquals(Boolean.FALSE, wolf.attr("scent_attracted"));
    }

    @Test
    void unreachablePreyMakesTheWolfGiveUp() {
        World world = room();
        Entity hunter = put(world, "狼", "wolf", 2, 2);
        hunter.setAttr("hp", 8);
        hunter.setAttr("hunting", true);

        Entity prey = put(world, "玩家", "player", 8, 2);
        prey.setAttr("hp", 20);
        hunter.setAttr("prey_id", prey.id());

        // 把狼围死
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                if (dx == 0 && dy == 0) continue;
                Entity wall = world.createEntity("墙", "terrain/wall");
                wall.setAttr("terrain", true);
                wall.setAttr("passable", false);
                world.move(wall, world.findByName("房间").get(0),
                        new Cell(2 + dx, 2 + dy));
            }
        }

        HandleResult result = engine().handle(world,
                new Intent(hunter, null, "chase", prey));

        assertTrue(result.changes().stream().anyMatch(c ->
                        c instanceof Change.StatusAdd s && "alert".equals(s.status())),
                "无路可走时应当转警惕：" + result.changes());
    }

    @Test
    void preyBackInsideTheAreaRestartsHunting() {
        World world = room();
        Entity hunter = wolf(world, 5, 5);
        hunter.setAttr("alert", true);
        hunter.setAttr("scent_attracted", false);
        hunter.setAttr("alert_x", 5);
        hunter.setAttr("alert_y", 5);
        Entity prey = put(world, "玩家", "player", 7, 5);
        prey.setAttr("hp", 20);
        hunter.setAttr("prey_id", prey.id());

        Intent decision = director().decide(world, hunter).orElseThrow();
        assertEquals("rehunt", decision.action(), "猎物回到区域内应当重新狩猎");
        assertEquals(prey, decision.target());

        HandleResult result = engine().handle(world,
                new Intent(hunter, null, "rehunt", prey));
        assertTrue(result.changes().stream().anyMatch(c ->
                        c instanceof Change.StatusAdd s && "hunting".equals(s.status())),
                result.changes().toString());
        assertTrue(result.changes().stream().anyMatch(c ->
                        c instanceof Change.StatusRemove s && "alert".equals(s.status())),
                result.changes().toString());
    }

    @Test
    void alertTargetsOnlyHumansAndAnimalsInsideTheArea() {
        World world = room();
        Entity hunter = wolf(world, 5, 5);
        hunter.setAttr("alert", true);
        hunter.setAttr("scent_attracted", false);
        hunter.setAttr("alert_x", 5);
        hunter.setAttr("alert_y", 5);

        Entity player = put(world, "玩家", "player", 7, 5);
        player.setAttr("hp", 20);
        player.setAttr("faction", "human");

        Entity goblin = put(world, "哥布林", "goblin", 6, 5);
        goblin.setAttr("hp", 10);
        goblin.setAttr("faction", "monster");

        Intent intent = director().decide(world, hunter).orElseThrow();
        assertEquals("chase", intent.action());
        assertEquals(player, intent.target(), "只打 human/animal，不打同类");

        // 玩家跑出 11×11：没有目标，只能徘徊
        world.move(player, world.findByName("房间").get(0), new Cell(11, 5));
        Intent prowl = director().decide(world, hunter).orElseThrow();
        assertEquals("prowl", prowl.action(), "目标离开区域就不再追");
    }

    @Test
    void losingThePreyClearsHunting() {
        World world = room();
        Entity hunter = wolf(world, 1, 5);
        hunter.setAttr("hunting", true);
        hunter.setAttr("prey_id", 999);

        HandleResult result = engine().handle(world,
                new Intent(hunter, null, "alert", null));

        assertTrue(result.changes().stream().anyMatch(c ->
                        c instanceof Change.StatusAdd s && "alert".equals(s.status())),
                result.changes().toString());
    }
}
