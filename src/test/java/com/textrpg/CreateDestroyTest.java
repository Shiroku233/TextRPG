package com.textrpg;

import com.textrpg.core.component.Cell;
import com.textrpg.core.component.Entity;
import com.textrpg.app.Session;
import com.textrpg.core.model.world.World;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 造物与销毁：{@code ENT_CREATE} 的 {@code at} 与 {@code ENT_DESTROY}。
 * <p>
 * 这两个 op 打通后，"采集"和"吃"才成立：
 * 前者需要凭空造东西并放在脚下，后者需要把东西从世界里拿掉。
 */
class CreateDestroyTest {

    @Test
    void forageCreatesBerryAtPlayersCell() {
        Session session = new Session();
        intoGrass(session);

        session.execute("forage");

        Entity berry = session.world().findByName("野果").get(0);
        assertEquals(new Cell(1, 8), session.world().cellOf(berry).orElseThrow(),
                "at + x/y 让它落在玩家脚下");
        assertTrue(berry.attr("nutrition", 0.0) >= 2.0, "营养是随机的，但有下限");
    }

    /** 把玩家放到草丛里，并给他"在草丛里"。forage 只认这个状态。 */
    private static void intoGrass(Session session) {
        Entity space = session.world().locationOf(session.player()).orElseThrow();
        session.world().move(session.player(), space, new Cell(1, 8));
        session.world().setEntityAttr(session.player(), "in_grass", true);
    }

    @Test
    void eatingDestroysTheFoodAndHeals() {
        Session session = new Session();
        session.world().setEntityAttr(session.player(), "hp", 10.0);
        intoGrass(session);

        session.execute("forage");
        Entity berry = session.world().findByName("野果").get(0);
        double nutrition = berry.attr("nutrition", 0.0);

        session.execute("take 野果");
        List<String> lines = session.execute("eat 野果");

        assertTrue(session.world().findByName("野果").isEmpty(), "吃完就该消失：" + lines);
        assertEquals(10.0 + nutrition, session.player().attr("hp", 0.0), 1e-9);
    }

    @Test
    void eatingWithoutNutritionIsRejected() {
        Session session = new Session();
        session.execute("take 石子");

        assertEquals(List.of("[提示] 条件不满足"), session.execute("eat 石子"));
    }

    @Test
    void eatingFromTheBagIsAllowed() {
        Session session = new Session();
        session.world().setEntityAttr(session.player(), "hp", 10.0);
        session.execute("forage");

        session.execute("bag 野果");       // 直接在背包里
        session.execute("eat 野果");       // 不用先拿在手上

        assertTrue(session.world().findByName("野果").isEmpty());
    }

    @Test
    void destroyingAContainerWithContentsIsRejected() {
        World world = new World();
        Entity box = world.createEntity("箱子", "item/box");
        Entity stone = world.createEntity("石头", "item/stone");
        world.move(stone, box);

        assertThrows(IllegalArgumentException.class, () -> world.destroyEntity(box));
        assertTrue(world.findByName("箱子").size() == 1, "拒绝之后箱子还在");
    }

    @Test
    void destroyedEntityIsGoneFromEveryIndex() {
        World world = new World();
        Entity room = world.createEntity("空地", "place/room");
        room.setAttr("grid_width", 4);
        room.setAttr("grid_height", 4);
        Entity stone = world.createEntity("石头", "item/stone");
        world.move(stone, room, new Cell(1, 1));

        world.destroyEntity(stone);

        assertTrue(world.findByName("石头").isEmpty());
        assertTrue(world.getAllEntity().stream().noneMatch(e -> e.id() == stone.id()));
        assertTrue(world.contents(room).isEmpty());
    }
}
