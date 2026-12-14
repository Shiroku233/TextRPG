package com.textrpg;

import com.textrpg.core.component.Entity;
import com.textrpg.core.content.base.ContentException;
import com.textrpg.core.content.load.InstanceLoader;
import com.textrpg.core.model.world.World;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 实例加载器的契约测试。
 * <p>
 * 重点不是"能读文件"，而是三件事：
 * 数值被归一化成 Double、缺资源会失败、坏文件报错带定位。
 */
class InstanceLoaderTest {

    private static final String TEST_ENTITIES = "/content/test-entities.yaml";

    @Test
    void loadsEntitiesFromYaml() {
        World world = new World();
        InstanceLoader.load(world, TEST_ENTITIES);

        List<Entity> goblins = world.findByPrototype("goblin");
        assertEquals(1, goblins.size());
        assertTrue(goblins.get(0).name().startsWith("哥布林"),
                "名字带 id 后缀是 W3 的约定：" + goblins.get(0).name());
        assertEquals(10.0, goblins.get(0).attr("hp", 0.0), 1e-9);
        assertEquals(2.0, goblins.get(0).attr("defense", 0.0), 1e-9);
    }

    @Test
    void playerIsRecognizedByPrototypeNotName() {
        World world = new World();
        InstanceLoader.load(world, TEST_ENTITIES);

        assertTrue(world.findByPrototype("player").get(0).name().startsWith("测试玩家"),
                "玩家应当靠 prototype 找，而不是显示名");
    }

    @Test
    void numericAttrsBecomeDoubleNotInteger() {
        World world = new World();
        InstanceLoader.load(world, TEST_ENTITIES);
        Entity goblin = world.findByPrototype("goblin").get(0);

        // Jackson 会把 YAML 的 10 解析成 Integer，加载器必须归一化成 Double，
        // 否则读取处（attr(key, 0.0)）会 ClassCastException。
        assertEquals(Double.class, goblin.attr("hp").getClass());
    }

    @Test
    void missingResourceFailsLoudly() {
        World world = new World();

        ContentException ex = assertThrows(ContentException.class,
                () -> InstanceLoader.load(world, "/content/does-not-exist.yaml"));

        assertTrue(ex.getMessage().contains("资源不存在"), ex.getMessage());
    }

    @Test
    void brokenYamlReportsResourceName() {
        World world = new World();

        ContentException ex = assertThrows(ContentException.class,
                () -> InstanceLoader.load(world, "/content/broken.yaml"));

        assertTrue(ex.getMessage().contains("broken.yaml"), ex.getMessage());
    }

    // ---------------- in / slot ----------------

    private static World roomWithGrid() {
        World world = new World();
        com.textrpg.core.component.Entity room =
                world.createEntity("房间", "place/room");
        room.setAttr("grid_width", 5);
        room.setAttr("grid_height", 5);
        return world;
    }

    @Test
    void inPlacesEntityIntoAContainer() {
        World world = roomWithGrid();

        InstanceLoader.load(world, "/content/in-chest.yaml");

        Entity chest = world.findByName("箱子").get(0);
        Entity apple = world.findByName("苹果").get(0);

        assertEquals(chest, world.parentOf(apple).orElseThrow());
        assertEquals("item/chest", chest.prototype(), "容器本体也按 at 放进了房间");
        assertEquals(1, world.contents(chest).size());
    }

    @Test
    void inWithSlotCreatesTheSlot() {
        World world = roomWithGrid();
        Entity tree = world.createEntity("苹果树", "terrain/tree");
        tree.setAttr("terrain", true);
        world.move(tree, world.findByName("房间").get(0), new com.textrpg.core.component.Cell(2, 2));

        InstanceLoader.load(world, "/content/in-slot.yaml");

        Entity apple = world.findByName("苹果").get(0);
        Entity slot = world.parentOf(apple).orElseThrow();

        assertEquals("树冠", slot.attr("slot_name"), "按需创建了树冠槽");
        assertEquals(tree, world.parentOf(slot).orElseThrow());
    }

    @Test
    void atAndInTogetherFail() {
        World world = roomWithGrid();

        ContentException ex = assertThrows(ContentException.class,
                () -> InstanceLoader.load(world, "/content/in-conflict.yaml"));

        assertTrue(ex.getMessage().contains("不能同时给 at 和 in"), ex.getMessage());
    }

    @Test
    void inNeedsUniqueContainer() {
        World world = roomWithGrid();
        Entity first = world.createEntity("箱子", "item/chest");
        Entity second = world.createEntity("箱子", "item/chest");
        world.move(first, world.findByName("房间").get(0), new com.textrpg.core.component.Cell(1, 1));
        world.move(second, world.findByName("房间").get(0), new com.textrpg.core.component.Cell(2, 2));

        ContentException ex = assertThrows(ContentException.class,
                () -> InstanceLoader.load(world, "/content/in-chest.yaml"));

        assertTrue(ex.getMessage().contains("应当唯一匹配"), ex.getMessage());
    }
}
