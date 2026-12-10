package com.textrpg;

import com.textrpg.core.component.Change;
import com.textrpg.core.component.Entity;
import com.textrpg.core.content.base.ContentException;
import com.textrpg.core.content.load.InstanceLoader;
import com.textrpg.core.content.catalog.PrototypeCatalog;
import com.textrpg.core.content.load.TerrainLoader;
import com.textrpg.core.engine.Applicator;
import com.textrpg.app.Session;
import com.textrpg.core.model.world.World;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 原型表：类型定义与实例分离。
 * <p>
 * 三层语义：原型默认值 → 实例覆盖；创建实体时还多一层 derivedFrom。
 */
class PrototypeTest {

    private static PrototypeCatalog catalog() {
        return PrototypeCatalog.load("/content/template/prototypes.yaml");
    }

    @Test
    void instanceTakesAttributesFromItsPrototype() {
        World world = new World();
        // 地区由地形创建；实体后加载
        TerrainLoader.load(world, "/content/world/district1/terrain.yaml", catalog());
        InstanceLoader.load(world, "/content/world/district1/instance.yaml", catalog());

        Entity slime = world.findByName("史莱姆").get(0);

        assertEquals(5.0, slime.attr("hp", 0.0), 1e-9);
        assertEquals(1.0, slime.attr("defense", 0.0), 1e-9);
        assertEquals(8.0, slime.attr("speed", 0.0), 1e-9, "史莱姆模板里是慢吞吞的 8 秒");
    }

    @Test
    void instanceAttrsOverrideThePrototype() {
        World world = new World();
        InstanceLoader.load(world, "/content/override.yaml", catalog());

        Entity weak = world.findByName("弱哥布林").get(0);

        assertEquals(3.0, weak.attr("hp", 0.0), 1e-9, "实例覆盖了 hp");
        assertEquals(2.0, weak.attr("defense", 0.0), 1e-9, "没覆盖的仍然来自模板");
    }

    @Test
    void unknownPrototypeFailsAtLoadTime() {
        World world = new World();

        assertThrows(ContentException.class,
                () -> InstanceLoader.load(world, "/content/unknown-prototype.yaml", catalog()));
    }

    @Test
    void emptyCatalogSkipsMergeAndValidation() {
        // 单元测试常用的空表模式：不合并、不校验，行为与引入原型表之前一致
        World world = new World();
        InstanceLoader.load(world, "/content/override.yaml", PrototypeCatalog.empty());

        Entity weak = world.findByName("弱哥布林").get(0);
        assertEquals(3.0, weak.attr("hp", 0.0), 1e-9);
        assertTrue(weak.attr("defense") == null, "没有模板就没有默认防御");
    }

    @Test
    void createdEntityGetsPrototypeDefaults() {
        World world = new World();

        // 一个只给了名字和原型的创建请求：属性应当全部来自模板
        Change.CreateEntity create = new Change.CreateEntity(
                "item/berry", "野果", null, null, null, Map.of());
        new Applicator(world, catalog()).apply(List.of(create));

        Entity berry = world.findByName("野果").get(0);
        assertEquals(0.03, berry.attr("mass", 0.0), 1e-9);
        assertEquals(2.0, berry.attr("nutrition", 0.0), 1e-9);
    }

    @Test
    void derivedEntityOverridesPrototypeButKeepsTheRest() {
        World world = new World();
        TerrainLoader.load(world, "/content/world/district1/terrain.yaml", catalog());
        InstanceLoader.load(world, "/content/world/district1/instance.yaml", catalog());
        Entity bottle = world.findByName("玻璃瓶").get(0);

        Change.CreateEntity create = new Change.CreateEntity(
                "item/shard", "碎片", bottle, null, null, Map.of("mass", 0.2));
        new Applicator(world, catalog()).apply(List.of(create));

        Entity shard = world.findByName("碎片").get(0);
        assertEquals(0.2, shard.attr("mass", 0.0), 1e-9, "attrs 最高优先级");
        assertEquals(1.0, shard.attr("sharpness", 0.0), 1e-9, "来自碎片模板");
        assertEquals(Boolean.TRUE, shard.attr("fragile"), "来自瓶子（derivedFrom）");
    }

    @Test
    void sessionStillWorksWithTheMigratedContent() {
        Session session = new Session();

        List<String> lines = session.execute("look 史莱姆");

        assertTrue(lines.stream().anyMatch(l -> l.contains("生命 = 5")), lines.toString());
    }
}
