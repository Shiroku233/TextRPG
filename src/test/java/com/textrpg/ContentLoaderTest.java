package com.textrpg;

import com.textrpg.content.ContentException;
import com.textrpg.content.ContentLoader;
import com.textrpg.component.Entity;
import com.textrpg.game.World;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 内容加载器的契约测试。
 * <p>
 * 重点不是"能读文件"，而是三件事：
 * 数值被归一化成 Double、缺资源会失败、坏文件报错带定位。
 */
class ContentLoaderTest {

    private static final String TEST_ENTITIES = "/content/test-entities.yaml";

    @Test
    void loadsEntitiesFromYaml() {
        World world = new World();
        ContentLoader.loadEntities(world, TEST_ENTITIES);

        List<Entity> goblins = world.findByPrototype("goblin");
        assertEquals(1, goblins.size());
        org.junit.jupiter.api.Assertions.assertTrue(
                goblins.get(0).name().startsWith("哥布林"),
                "名字带 id 后缀是 W3 的约定：" + goblins.get(0).name());
        assertEquals(10.0, goblins.get(0).attr("hp", 0.0), 1e-9);
        assertEquals(2.0, goblins.get(0).attr("defense", 0.0), 1e-9);
    }

    @Test
    void playerIsRecognizedByPrototypeNotName() {
        World world = new World();
        ContentLoader.loadEntities(world, TEST_ENTITIES);

        org.junit.jupiter.api.Assertions.assertTrue(
                world.findByPrototype("player").get(0).name().startsWith("测试玩家"),
                "玩家应当靠 prototype 找，而不是显示名");
    }

    @Test
    void numericAttrsBecomeDoubleNotInteger() {
        World world = new World();
        ContentLoader.loadEntities(world, TEST_ENTITIES);
        Entity goblin = world.findByPrototype("goblin").get(0);

        // Jackson 会把 YAML 的 10 解析成 Integer，加载器必须归一化成 Double，
        // 否则读取处（attr(key, 0.0)）会 ClassCastException。
        assertEquals(Double.class, goblin.attr("hp").getClass());
    }

    @Test
    void missingResourceFailsLoudly() {
        World world = new World();

        ContentException ex = assertThrows(ContentException.class,
                () -> ContentLoader.loadEntities(world, "/content/does-not-exist.yaml"));

        assertTrue(ex.getMessage().contains("资源不存在"), ex.getMessage());
    }

    @Test
    void brokenYamlReportsResourceName() {
        World world = new World();

        ContentException ex = assertThrows(ContentException.class,
                () -> ContentLoader.loadEntities(world, "/content/broken.yaml"));

        assertTrue(ex.getMessage().contains("broken.yaml"), ex.getMessage());
    }
}
