package com.textrpg;

import com.textrpg.app.SaveException;
import com.textrpg.app.SaveGame;
import com.textrpg.app.Session;
import com.textrpg.core.component.Cell;
import com.textrpg.core.component.Change;
import com.textrpg.core.component.Entity;
import com.textrpg.core.content.load.TemplateLoader;
import com.textrpg.core.engine.Applicator;
import com.textrpg.core.model.world.Containers;
import com.textrpg.core.model.world.Stacks;
import com.textrpg.core.model.world.World;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 堆叠系统的行为契约。
 * <p>
 * 重点不是“能不能显示 ×N”，而是：真实物品模型、数量守恒、堆叠体只占一个外层实体、
 * 转移合并、单件动作、拆堆、存档校验。
 */
class StackTest {

    private static Entity makeStone(World world, String name) {
        Entity stone = world.createEntity(name, "item/stone");
        stone.setAttr("mass", 0.1);
        stone.setAttr("stackable", true);
        stone.setAttr("max_stack", 20.0);
        return stone;
    }

    private static Entity playerCellSpace(Session session) {
        return session.world().locationOf(session.player()).orElseThrow();
    }

    private static Cell playerCell(Session session) {
        return session.world().cellOf(session.player()).orElseThrow();
    }

    private static void putOnPlayerCell(Session session, Entity... items) {
        World world = session.world();
        Entity space = playerCellSpace(session);
        Cell cell = playerCell(session);
        for (Entity item : items) {
            world.move(item, space, cell);
        }
    }

    private static List<Entity> stacksNamed(World world, String baseName) {
        return world.findByName(baseName).stream()
                .filter(Stacks::isStack)
                .toList();
    }

    private static List<Entity> leavesNamed(World world, String baseName) {
        return world.findByName(baseName).stream()
                .filter(e -> !Stacks.isStack(e))
                .toList();
    }

    private static Entity hand(Session session) {
        return Containers.handOf(session.world(), session.player());
    }

    private static Entity bag(Session session) {
        return Containers.equippedContainerOf(session.world(), session.player());
    }

    @Test
    void takingAStackCountsAsOneHandSlot() {
        Session session = new Session(false);
        World world = session.world();
        Entity a = makeStone(world, "试炼石");
        Entity b = makeStone(world, "试炼石");
        putOnPlayerCell(session, a, b);
        Stacks.mergeEntity(world, a);

        List<String> lines = session.execute("take 试炼石");

        Entity hand = hand(session);
        List<Entity> contents = world.contents(hand);
        assertEquals(1, contents.size(), "一堆在手里只占一个实体：" + lines);
        Entity stack = contents.get(0);
        assertTrue(Stacks.isStack(stack), "手里应当是堆叠体");
        assertEquals(2, Stacks.count(stack));
        assertTrue(Stacks.count(stack) <= 20);
    }

    @Test
    void partialTakeSplitsStackAndMovesOnlyRequestedAmount() {
        Session session = new Session(false);
        World world = session.world();
        world.move(session.player(), playerCellSpace(session), new Cell(4, 10));
        Entity chest = world.findByName("木箱").get(0);
        session.execute("take 木箱");

        Entity stack = world.contents(chest).stream()
                .filter(Stacks::isStack).findFirst().orElseThrow();
        assertEquals(2, Stacks.count(stack));

        List<String> lines = session.execute("take " + stack.name() + " 1 from " + chest.name());

        List<Entity> inHand = world.contents(hand(session)).stream()
                .filter(e -> "item/apple".equals(e.prototype())).toList();
        assertEquals(1, inHand.size(), "手上有且只有一个苹果：" + lines);
        assertFalse(Stacks.isStack(inHand.get(0)), "拆出的 1 件应为普通物品");

        List<Entity> left = world.contents(chest).stream()
                .filter(e -> "item/apple".equals(e.prototype())).toList();
        assertEquals(1, left.size(), "箱子里还剩一个苹果");
        assertFalse(Stacks.isStack(left.get(0)), "剩余 1 件应还原为普通物品");
    }

    @Test
    void partialStowMergesIntoExistingStackInBag() {
        Session session = new Session(false);
        World world = session.world();
        Entity hand = hand(session);
        Entity bag = bag(session);

        Entity h1 = makeStone(world, "试炼石");
        Entity h2 = makeStone(world, "试炼石");
        Entity h3 = makeStone(world, "试炼石");
        world.move(h1, hand);
        world.move(h2, hand);
        world.move(h3, hand);
        Stacks.mergeEntity(world, h1);
        Entity handStack = stacksNamed(world, "试炼石").stream()
                .filter(s -> world.parentOf(s).orElseThrow().id() == hand.id())
                .findFirst().orElseThrow();
        assertEquals(3, Stacks.count(handStack));

        Entity b1 = makeStone(world, "试炼石");
        Entity b2 = makeStone(world, "试炼石");
        world.move(b1, bag);
        world.move(b2, bag);
        Stacks.mergeEntity(world, b1);
        Entity bagStack = stacksNamed(world, "试炼石").stream()
                .filter(s -> world.parentOf(s).orElseThrow().id() == bag.id())
                .findFirst().orElseThrow();
        assertEquals(2, Stacks.count(bagStack));

        List<String> lines = session.execute("stow " + handStack.name() + " 1");

        Entity remainingHandStack = stacksNamed(world, "试炼石").stream()
                .filter(s -> world.parentOf(s).orElseThrow().id() == hand.id())
                .findFirst().orElseThrow();
        Entity mergedBagStack = stacksNamed(world, "试炼石").stream()
                .filter(s -> world.parentOf(s).orElseThrow().id() == bag.id())
                .findFirst().orElseThrow();
        assertEquals(2, Stacks.count(remainingHandStack), "手里还剩 2 件：" + lines);
        assertEquals(3, Stacks.count(mergedBagStack), "背包里的 2 件与新放入的 1 件合并");
    }

    @Test
    void throwUnitActionExtractsOneFromStack() {
        Session session = new Session(false);
        World world = session.world();
        Entity hand = hand(session);
        Entity goblin = world.findByName("哥布林").get(0);
        assertEquals(10.0, goblin.attr("hp", 0.0), 1e-9);

        Entity a = makeStone(world, "试炼石");
        Entity b = makeStone(world, "试炼石");
        world.move(a, hand);
        world.move(b, hand);
        Stacks.mergeEntity(world, a);
        Entity stack = stacksNamed(world, "试炼石").get(0);
        assertEquals(2, Stacks.count(stack));

        List<String> lines = session.execute("throw " + stack.name() + " to " + goblin.name());

        assertEquals(7.0, goblin.attr("hp", 0.0), 1e-9,
                "只投出一件：质量 0.1 × 30 = 3：" + lines);
        Entity space = world.locationOf(goblin).orElseThrow();
        Cell goblinCell = world.cellOf(goblin).orElseThrow();
        List<Entity> stones = leavesNamed(world, "试炼石");
        assertEquals(2, stones.size(), "两件真实物品都还在：" + lines);
        assertEquals(1, stones.stream().filter(e -> world.parentOf(e).orElseThrow().id() == hand.id()).count(),
                "手里应剩一件");
        assertEquals(1, stones.stream().filter(e -> goblinCell.equals(world.cellOf(e).orElse(null))
                        && world.isOnGround(e)).count(),
                "投出的一件落在目标格");
    }

    @Test
    void failedUnitActionRestoresStack() {
        Session session = new Session(false);
        World world = session.world();
        Entity goblin = world.findByName("哥布林").get(0);
        Entity a = makeStone(world, "试炼石");
        Entity b = makeStone(world, "试炼石");
        putOnPlayerCell(session, a, b);
        Stacks.mergeEntity(world, a);

        // 石头还在地上，不是拿在手里：单件动作拆出 1 件后规则不成立，随后应合并回去。
        List<String> lines = session.execute("throw 试炼石 to " + goblin.name());

        assertEquals(10.0, goblin.attr("hp", 0.0), 1e-9, lines.toString());
        List<Entity> stacks = stacksNamed(world, "试炼石");
        assertEquals(1, stacks.size(), "失败后应恢复为一个堆叠体：" + lines);
        assertEquals(2, Stacks.count(stacks.get(0)));
        assertEquals(2, world.contents(stacks.get(0)).size());
    }

    @Test
    void splitCreatesSeparateGroupsAndSurvivesSaveLoad() {
        Session session = new Session(false);
        World world = session.world();
        Entity a = makeStone(world, "试炼石");
        Entity b = makeStone(world, "试炼石");
        Entity c = makeStone(world, "试炼石");
        Entity d = makeStone(world, "试炼石");
        putOnPlayerCell(session, a, b, c, d);
        Stacks.mergeEntity(world, a);

        List<String> lines = session.execute("split 试炼石 1");

        List<Entity> stacks = stacksNamed(world, "试炼石");
        assertEquals(1, stacks.size(), "拆出 1 件后原堆应为 3 件：" + lines);
        assertEquals(3, Stacks.count(stacks.get(0)));
        List<Entity> leaves = leavesNamed(world, "试炼石");
        assertEquals(4, leaves.size(), "真实物品总数不变");
        assertTrue(world.contents(stacks.get(0)).size() == 3);

        Entity player = session.player();
        SaveGame save = session.snapshot();
        Session loaded = new Session(false);
        loaded.restore(save);

        World lw = loaded.world();
        List<Entity> loadedStacks = stacksNamed(lw, "试炼石");
        assertEquals(1, loadedStacks.size(), "读档保留拆出来的独立组");
        assertEquals(3, Stacks.count(loadedStacks.get(0)));
        assertEquals(3, lw.contents(loadedStacks.get(0)).size());
        assertEquals(4, leavesNamed(lw, "试炼石").size());
        assertEquals(loaded.player().id(), player.id());
    }

    @Test
    void maximumStackSizeSplitsIntoMultipleGroups() {
        Session session = new Session(false);
        World world = session.world();
        Entity first = null;
        for (int i = 0; i < 23; i++) {
            Entity stone = makeStone(world, "试炼石");
            putOnPlayerCell(session, stone);
            if (first == null) first = stone;
        }
        Stacks.mergeEntity(world, first);

        List<Integer> counts = stacksNamed(world, "试炼石").stream()
                .map(Stacks::count)
                .sorted(Comparator.reverseOrder())
                .toList();
        assertEquals(List.of(20, 3), counts, "超过 max_stack 应拆成两个合法堆叠体");
    }

    @Test
    void lootingContainerMovesStackAsWhole() {
        Session session = new Session(false);
        World world = session.world();
        world.move(session.player(), playerCellSpace(session), new Cell(4, 10));
        Entity chest = world.findByName("木箱").get(0);

        List<String> lines = session.execute("loot " + chest.name());

        Entity hand = hand(session);
        assertEquals(1, world.contents(hand).size(), "搜刮应把整堆搬进手里，而不是拆成两份：" + lines);
        Entity carried = world.contents(hand).get(0);
        assertTrue(Stacks.isStack(carried));
        assertEquals("item/apple", Stacks.ref(carried));
        assertEquals(2, Stacks.count(carried));
        assertTrue(world.contents(chest).isEmpty(), "木箱里的内容物已被搜走");
    }

    @Test
    void lookOnStackShowsCountAndTotalMassWithoutLeafListing() {
        Session session = new Session(false);
        Entity a = makeStone(session.world(), "试炼石");
        Entity b = makeStone(session.world(), "试炼石");
        putOnPlayerCell(session, a, b);
        Stacks.mergeEntity(session.world(), a);

        List<String> lines = session.execute("look 试炼石");

        assertTrue(lines.stream().anyMatch(l -> l.contains("×2")), lines.toString());
        assertTrue(lines.stream().anyMatch(l -> l.contains("数量: 2")), lines.toString());
        assertTrue(lines.stream().anyMatch(l -> l.contains("总质量")), lines.toString());
        assertTrue(lines.stream().noneMatch(l -> l.contains("里面:")), lines.toString());
    }

    @Test
    void malformedStackCountIsRejectedOnRestore() {
        Session session = new Session(false);
        SaveGame good = session.snapshot();
        Entity appleStack = session.world().findByName("苹果").stream()
                .filter(Stacks::isStack).findFirst().orElseThrow();

        List<SaveGame.SavedEntity> entities = new ArrayList<>();
        for (SaveGame.SavedEntity e : good.entities()) {
            Map<String, Object> attrs = new LinkedHashMap<>(e.attrs());
            if (e.id() == appleStack.id()) attrs.put("count", 99.0);
            entities.add(new SaveGame.SavedEntity(e.id(), e.prototype(), e.name(), attrs));
        }
        SaveGame bad = new SaveGame(good.schemaVersion(), good.gameVersion(), good.time(),
                good.playerId(), good.nextId(), good.nextTerrainId(), good.aiNextAt(),
                entities, good.parents(), good.cells(), good.worldSeed());

        Session loaded = new Session(false);
        assertThrows(SaveException.class, () -> loaded.restore(bad),
                "count 与内部真实物品数不一致的存档必须被拒绝");
    }

    @Test
    void legacySaveWithoutStackWrapperRegroupsLooseItems() {
        Session session = new Session(false);
        World world = session.world();
        Entity chest = world.findByName("木箱").get(0);
        Entity appleStack = world.contents(chest).stream()
                .filter(Stacks::isStack).findFirst().orElseThrow();

        // 把唯一一个堆叠体拆成两件普通物品，模拟没有堆叠体的旧世界。
        Stacks.splitOff(world, appleStack, 1);
        assertFalse(Stacks.hasAnyStack(world), "初始世界应只有这一处堆叠体");

        SaveGame good = session.snapshot();
        List<SaveGame.SavedEntity> entities = new ArrayList<>();
        for (SaveGame.SavedEntity e : good.entities()) {
            Map<String, Object> attrs = new LinkedHashMap<>(e.attrs());
            if (e.id() == session.player().id()) {
                attrs.remove("stack_layout_v1");
            }
            if ("item/apple".equals(e.prototype())) {
                attrs.remove("stackable");
                attrs.remove("max_stack");
            }
            entities.add(new SaveGame.SavedEntity(e.id(), e.prototype(), e.name(), attrs));
        }
        SaveGame legacy = new SaveGame(good.schemaVersion(), good.gameVersion(), good.time(),
                good.playerId(), good.nextId(), good.nextTerrainId(), good.aiNextAt(),
                entities, good.parents(), good.cells(), good.worldSeed());

        Session loaded = new Session(false);
        loaded.restore(legacy);

        Entity loadedChest = loaded.world().findByName("木箱").get(0);
        List<Entity> inside = loaded.world().contents(loadedChest);
        assertEquals(1, inside.size(), "旧档散落的两个苹果应在读档后整理成堆");
        assertTrue(Stacks.isStack(inside.get(0)));
        assertEquals(2, Stacks.count(inside.get(0)));
        assertEquals(2, loaded.world().contents(inside.get(0)).size());
    }

    @Test
    void createdStackableItemsAreAutomaticallyGrouped() {
        World world = new World();
        Entity room = world.createEntity("房间", "place/room");
        room.setAttr("grid_width", 5);
        room.setAttr("grid_height", 5);
        Applicator applicator = new Applicator(world, TemplateLoader.load().prototypes());

        applicator.apply(List.of(
                new Change.CreateEntity("item/stone", "石子", null, room,
                        new Cell(1, 1), Map.of()),
                new Change.CreateEntity("item/stone", "石子", null, room,
                        new Cell(1, 1), Map.of())));

        List<Entity> stacks = world.contents(room).stream()
                .filter(Stacks::isStack).toList();
        assertEquals(1, stacks.size(), "ENT_CREATE 连续生成同质物品应自动成堆");
        assertEquals(2, Stacks.count(stacks.get(0)));
    }
}
