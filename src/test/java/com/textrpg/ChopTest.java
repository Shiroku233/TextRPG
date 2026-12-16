package com.textrpg;

import com.textrpg.app.Session;
import com.textrpg.core.component.Cell;
import com.textrpg.core.component.Entity;
import com.textrpg.core.model.world.World;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * S3：砍树。
 * <p>
 * 三个契约：斧力决定耗时；树有独立耐久（不是 hp）；砍倒时弹出树下的人、掉出木头与树桩。
 */
class ChopTest {

    /** 玩家站在 (10,10)，旁边 (11,10) 有一棵树。 */
    private static Session sessionWithTree() {
        Session session = new Session(false);
        World world = session.world();
        Entity space = world.locationOf(session.player()).orElseThrow();
        world.move(session.player(), space, new Cell(10, 10));

        Entity tree = world.createEntity("树", "terrain/tree");
        tree.setAttr("terrain", true);
        tree.setAttr("passable", true);
        tree.setAttr("enter_slot", "树下");
        tree.setAttr("chop_hp", 10);
        world.move(tree, space, new Cell(11, 10));
        return session;
    }

    private static Entity tree(Session session) {
        return session.world().findByPrototype("terrain/tree").stream()
                .filter(t -> session.world().cellOf(t).orElse(null).equals(new Cell(11, 10)))
                .findFirst().orElseThrow();
    }

    private static Entity giveAxe(Session session, double power) {
        Entity axe = session.world().createEntity("斧头", "item/axe");
        axe.setAttr("axe_power", power);
        session.world().move(axe, session.player());
        return axe;
    }

    @Test
    void everyChopTakesTenSecondsRegardlessOfAxePower() {
        for (double power : new double[]{0.5, 1.5, 5.0}) {
            Session session = sessionWithTree();
            Entity axe = giveAxe(session, power);
            long before = session.world().now();

            session.execute("chop " + tree(session).name() + " with " + axe.name());

            assertEquals(10L, session.world().now() - before,
                    "斧力 " + power + " 不该改变耗时");
        }
    }

    @Test
    void axePowerIsTheDamageAndTouchesDurability() {
        for (double[] c : new double[][]{{0.5, 9.5}, {1.5, 8.5}, {5.0, 5.0}}) {
            Session session = sessionWithTree();
            Entity axe = giveAxe(session, c[0]);

            session.execute("chop " + tree(session).name() + " with " + axe.name());

            assertEquals(c[1], tree(session).attr("chop_hp", 0.0), 1e-9,
                    "斧力 " + c[0] + " 应当扣掉这么多耐久");
        }
    }

    @Test
    void choppingDownEjectsOccupantsAndLeavesWoodAndStump() {
        Session session = sessionWithTree();
        World world = session.world();
        Entity axe = giveAxe(session, 1.5);
        Entity tree = tree(session);
        tree.setAttr("chop_hp", 1.5);

        Entity space = world.locationOf(session.player()).orElseThrow();
        Entity under = world.slotOf(tree, "树下");
        world.move(session.player(), under);

        Entity apple = world.createEntity("苹果", "item/apple");
        world.move(apple, world.slotOf(tree, "树冠"));

        session.execute("chop " + tree.name() + " with " + axe.name());

        assertTrue(world.findById(tree.id()).isEmpty(), "树应当消失");
        assertTrue(world.terrainAt(space, new Cell(11, 10))
                        .map(t -> "terrain/stump".equals(t.prototype())).orElse(false),
                "原地应当留下树桩");

        assertEquals(space, world.parentOf(session.player()).orElseThrow(),
                "树下的人要被弹到地上");
        assertEquals(new Cell(11, 10), world.cellOf(session.player()).orElseThrow());
        assertEquals(space, world.parentOf(apple).orElseThrow(), "树冠的苹果要掉到地上");

        // 木头现在可能被整理成堆叠体：按真实木头物品数（含堆叠体内部）统计。
        long wood = world.findByPrototype("item/wood").stream()
                .filter(e -> world.cellOf(e).orElse(null).equals(new Cell(11, 10)))
                .count();
        assertTrue(wood >= 1 && wood <= 3, "木头应当是 1-3 根，实际 " + wood);
    }

    @Test
    void chopWithoutAxeIsRefused() {
        Session session = sessionWithTree();
        Entity tree = tree(session);

        List<String> lines = session.execute("chop " + tree.name());

        assertTrue(lines.stream().anyMatch(l -> l.contains("斧力")), lines.toString());
        assertEquals(10.0, tree.attr("chop_hp", 0.0), 1e-9, "没砍动就不该扣耐久");
    }
}
