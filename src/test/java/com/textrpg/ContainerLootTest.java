package com.textrpg;

import com.textrpg.app.Session;
import com.textrpg.core.component.Cell;
import com.textrpg.core.component.Entity;
import com.textrpg.core.model.world.Containers;
import com.textrpg.core.model.world.World;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 装备、本体容器、容器操作与战利品/尸体机制。
 */
class ContainerLootTest {

    private static Entity byName(Session session, String name) {
        return session.world().findByName(name).get(0);
    }

    private static Entity handOf(Session session) {
        return Containers.handOf(session.world(), session.player());
    }

    private static Entity bagOf(Session session) {
        return Containers.equippedContainerOf(session.world(), session.player());
    }

    private static List<Entity> directContents(Session session, Entity container) {
        List<Entity> out = new ArrayList<>();
        for (Entity child : session.world().contents(container)) {
            if (!Containers.isIntrinsic(child)) out.add(child);
        }
        return out;
    }

    private static void movePlayer(Session session, int x, int y) {
        World world = session.world();
        Entity space = world.locationOf(session.player()).orElseThrow();
        world.move(session.player(), space, new Cell(x, y));
    }

    private static List<String> rabbitLootPrototypes(long seed) {
        Session session = new Session(false, seed);
        Entity rabbit = byName(session, "野兔");
        session.world().setEntityAttr(rabbit, "hp", 0.0);
        session.execute("wait");
        Entity corpse = byName(session, "野兔（尸体）");
        return directContents(session, corpse).stream()
                .map(Entity::prototype)
                .sorted()
                .toList();
    }

    @Test
    void playerHasHandContainerAndEquippedBackpack() {
        Session session = new Session(false);
        Entity hand = handOf(session);
        Entity bag = bagOf(session);

        assertNotNull(hand);
        assertEquals("body/hand", hand.prototype());
        assertTrue(Boolean.TRUE.equals(hand.attr("intrinsic")));
        assertEquals(session.player(), session.world().parentOf(hand).orElseThrow());

        assertNotNull(bag);
        assertEquals("item/bag", bag.prototype());
        assertTrue(Boolean.TRUE.equals(bag.attr("equipped")));
        assertEquals(session.player(), session.world().parentOf(bag).orElseThrow());
    }

    @Test
    void handItemsLiveInHandContainerAndCanMoveToBag() {
        Session session = new Session(false);
        session.execute("take 木棍");
        Entity stick = byName(session, "木棍");
        assertEquals(handOf(session), session.world().parentOf(stick).orElseThrow());

        session.execute("stow 木棍");
        assertEquals(bagOf(session), session.world().parentOf(stick).orElseThrow());

        session.execute("hold 木棍");
        assertEquals(handOf(session), session.world().parentOf(stick).orElseThrow());
    }

    @Test
    void equipmentCanBeUnequippedAndReequipped() {
        Session session = new Session(false);
        Entity bag = bagOf(session);

        List<String> lines = session.execute("unequip 背包");
        assertEquals(handOf(session), session.world().parentOf(bag).orElseThrow(), lines.toString());
        assertNull(Containers.equippedContainerOf(session.world(), session.player()));

        lines = session.execute("equip 背包");
        assertEquals(session.player(), session.world().parentOf(bag).orElseThrow(), lines.toString());
        assertTrue(Boolean.TRUE.equals(bag.attr("equipped")));
    }

    @Test
    void droppingEquippedBagKeepsItsContents() {
        Session session = new Session(false);
        session.execute("bag 木棍");
        Entity bag = bagOf(session);
        Entity stick = byName(session, "木棍");
        assertEquals(bag, session.world().parentOf(stick).orElseThrow());

        session.execute("drop 背包");

        assertNull(Containers.equippedContainerOf(session.world(), session.player()));
        assertFalse(Boolean.TRUE.equals(bag.attr("equipped")));
        assertTrue(session.world().isOnGround(bag), "放下的背包应当在地面上");
        assertEquals(bag, session.world().parentOf(stick).orElseThrow(), "背包里的东西保持在里面");
    }

    @Test
    void livingGoblinGearIsInaccessibleButDropsOnDeath() {
        Session session = new Session(false);
        Entity goblin = byName(session, "哥布林");
        Entity goblinBag = byName(session, "哥布林的背包");
        Entity coin = byName(session, "金币");
        Entity knife = byName(session, "生锈的匕首");
        Entity space = session.world().locationOf(goblin).orElseThrow();

        assertEquals("item/bag", goblinBag.prototype());
        assertEquals("item/coin", coin.prototype());
        assertTrue(Boolean.TRUE.equals(goblinBag.attr("equipped")));

        assertEquals(List.of("[提示] 条件不满足"), session.execute("take 金币"));
        assertEquals(List.of("[提示] 条件不满足"), session.execute("take 生锈的匕首"));
        assertEquals(List.of("[提示] 装备着的背包要放下后才能搜刮"),
                session.execute("loot 哥布林的背包"));

        List<String> looked = session.execute("look 哥布林的背包");
        assertTrue(looked.stream().noneMatch(line -> line.contains("金币")),
                "别人装备中的背包内容不可见：" + looked);

        session.execute("attack 哥布林");
        session.execute("attack 哥布林");
        session.execute("attack 哥布林");
        Entity corpse = byName(session, "哥布林（尸体）");

        assertFalse(Boolean.TRUE.equals(goblinBag.attr("equipped")), "死亡后背包脱装备");
        assertEquals(space, session.world().parentOf(goblinBag).orElse(null),
                "背包整件掉落到本格");
        assertEquals(goblinBag, session.world().parentOf(coin).orElse(null),
                "背包内容保持在里面");
        assertEquals(space, session.world().parentOf(knife).orElse(null),
                "手上的匕首掉落到本格");

        Entity corpseHand = Containers.bodyContainersOf(session.world(), corpse).stream()
                .filter(body -> "hand".equals(String.valueOf(body.attr("body_type", ""))))
                .findFirst().orElseThrow();
        assertTrue(session.world().contents(corpseHand).isEmpty(),
                "本体容器内容清空，容器本身留在尸体上");

        List<String> looted = session.execute("loot 哥布林的背包");
        assertTrue(looted.stream().anyMatch(line -> line.contains("金币")), looted.toString());
        assertEquals(handOf(session), session.world().parentOf(coin).orElseThrow());
    }

    @Test
    void recursiveMassBlocksNestedContainerOverflow() {
        Session session = new Session(false);
        movePlayer(session, 4, 10);       // 仓房门口，旁边是木箱 (4,11)
        session.execute("take 木箱");      // 木箱 3.0 + 箱内两个苹果 0.2

        Entity bag = bagOf(session);
        session.world().setEntityAttr(bag, "capacity", 3.1);
        List<String> lines = session.execute("put 木箱 to 背包");
        assertEquals(List.of("[叙述] 那里放不下了"), lines,
                "按递归总质量 3.2 判断，不能只看木箱本身的 3.0");

        session.world().setEntityAttr(bag, "capacity", 3.2);
        lines = session.execute("put 木箱 to 背包");
        assertEquals(bag, session.world().parentOf(byName(session, "木箱")).orElse(null),
                lines.toString());
    }

    @Test
    void animalCorpseGetsLootTableItemsInsideAndLootMovesThem() {
        Session session = new Session(false, 1234L);
        Entity rabbit = byName(session, "野兔");
        Cell cell = session.world().cellOf(rabbit).orElseThrow();
        movePlayer(session, cell.x() + 1, cell.y());
        session.world().setEntityAttr(rabbit, "hp", 0.0);
        session.execute("wait");

        Entity corpse = byName(session, "野兔（尸体）");
        assertTrue(Boolean.TRUE.equals(corpse.attr("dead")));
        assertTrue(Containers.isLootable(corpse));
        assertEquals("animal", corpse.attr("loot_table"));
        assertEquals(10.0, corpse.attr("capacity", 0.0), 1e-9);
        assertTrue(directContents(session, corpse).stream()
                        .anyMatch(e -> "item/raw_meat".equals(e.prototype())),
                "必掉的生肉应在尸体内部");
        assertTrue(Containers.bodyContainersOf(session.world(), corpse).stream()
                        .allMatch(body -> session.world().contents(body).isEmpty()),
                "动物嘴部容器内容也应清空");

        List<String> looked = session.execute("look 野兔（尸体）");
        assertTrue(looked.stream().anyMatch(line -> line.contains("生肉")), looked.toString());

        List<String> looted = session.execute("loot 野兔（尸体）");
        assertTrue(looted.stream().anyMatch(line -> line.contains("生肉")), looted.toString());
        assertTrue(directContents(session, corpse).stream()
                        .noneMatch(e -> "item/raw_meat".equals(e.prototype())),
                "搜刮后生肉应离开尸体");
    }

    @Test
    void corpseDecaySpillsLootButKeepsNestedContainersIntact() {
        Session session = new Session(false, 1234L);
        Entity rabbit = byName(session, "野兔");
        Cell cell = session.world().cellOf(rabbit).orElseThrow();
        movePlayer(session, cell.x() + 1, cell.y());
        session.world().setEntityAttr(rabbit, "hp", 0.0);
        session.execute("wait");

        Entity corpse = byName(session, "野兔（尸体）");
        World world = session.world();
        Entity space = world.locationOf(corpse).orElseThrow();
        List<Entity> bodies = Containers.bodyContainersOf(world, corpse);

        // 往尸体里塞一个装着金币的背包（测试中直接构造，避免占用玩家手部）。
        Entity bag = world.createEntity("测试背包", "item/bag");
        bag.setAttr("mass", 0.5);
        bag.setAttr("container", true);
        bag.setAttr("capacity", 5.0);
        bag.setAttr("lootable", true);
        Entity coin = world.createEntity("测试金币", "item/coin");
        coin.setAttr("mass", 0.01);
        world.move(coin, bag);
        world.move(bag, corpse);

        world.setEntityAttr(corpse, "corpse_until", (double) (world.now() + 1));
        session.execute("wait");

        assertTrue(world.findByName("野兔（尸体）").isEmpty(), "尸体到期应当消失");
        assertEquals(space, world.parentOf(bag).orElse(null), "背包整件落到地面");
        assertEquals(bag, world.parentOf(coin).orElse(null), "背包里的东西保持在里面");
        for (Entity body : bodies) {
            assertTrue(world.findById(body.id()).isEmpty(), "本体容器随尸体消失");
        }
    }

    @Test
    void lootTableRollsAreDeterministicForTheSameSeed() {
        List<String> first = rabbitLootPrototypes(77L);
        List<String> second = rabbitLootPrototypes(77L);

        assertTrue(first.contains("item/raw_meat"), first.toString());
        assertEquals(first, second, "同一世界种子下掉落结果应可复现");
    }

    @Test
    void playerDeathDropsHandAndBagThenRespawns() {
        Session session = new Session(false);
        session.execute("bag 木棍");
        session.execute("take 石子");

        Entity bag = bagOf(session);
        Entity stick = byName(session, "木棍");
        Entity stone = byName(session, "石子");
        Entity space = session.world().locationOf(session.player()).orElseThrow();
        Cell deathCell = session.world().cellOf(session.player()).orElseThrow();

        session.world().setEntityAttr(session.player(), "hp", 0.0);
        session.execute("wait");

        assertFalse(session.player().hasAttr("dead"), "玩家立即复活");
        assertNull(bagOf(session), "背包已被掉落");
        assertEquals(space, session.world().parentOf(bag).orElse(null));
        assertEquals(deathCell, session.world().cellOf(bag).orElseThrow());
        assertEquals(bag, session.world().parentOf(stick).orElse(null));
        assertEquals(space, session.world().parentOf(stone).orElse(null));
        assertEquals(deathCell, session.world().cellOf(stone).orElseThrow());
        assertTrue(session.world().contents(handOf(session)).isEmpty(), "复活时手部容器为空");

        Entity shrine = byName(session, "重生石");
        assertEquals(session.world().cellOf(shrine).orElseThrow(),
                session.world().cellOf(session.player()).orElseThrow());
    }
}
