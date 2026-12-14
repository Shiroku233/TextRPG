package com.textrpg;

import com.textrpg.core.component.Entity;
import com.textrpg.core.model.world.World;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 身份与命名：名字里带 id，查找支持"基础名"。
 * <p>
 * 解决的问题：折断两次会得到两个"断木棍"，没有 id 就无法分别指名。
 */
class IdentityTest {

    @Test
    void creatingEntityAppendsItsId() {
        World world = new World();
        Entity stick = world.createEntity("木棍", "item/stick");

        assertEquals("木棍#" + stick.id(), stick.name());
    }

    @Test
    void findByNameAcceptsBaseName() {
        World world = new World();
        Entity stick = world.createEntity("木棍", "item/stick");

        assertEquals(List.of(stick), world.findByName("木棍"));
    }

    @Test
    void findByNameAcceptsFullName() {
        World world = new World();
        Entity stick = world.createEntity("木棍", "item/stick");

        assertEquals(List.of(stick), world.findByName(stick.name()));
    }

    @Test
    void ambiguousBaseNameReturnsAll() {
        World world = new World();
        Entity first = world.createEntity("断木棍", "item/stick");
        Entity second = world.createEntity("断木棍", "item/stick");

        List<Entity> hits = world.findByName("断木棍");

        assertEquals(2, hits.size());
        assertTrue(hits.containsAll(List.of(first, second)));
    }

    @Test
    void unknownNameReturnsEmpty() {
        World world = new World();
        world.createEntity("木棍", "item/stick");

        assertTrue(world.findByName("石头").isEmpty());
        assertTrue(world.findByName("木棍#999").isEmpty(), "不存在的 id 不该靠前缀蒙对");
    }

    @Test
    void renameKeepsTheIdSuffix() {
        World world = new World();
        Entity stick = world.createEntity("木棍", "item/stick");

        world.rename(stick, "老伙计");

        assertEquals("老伙计#" + stick.id(), stick.name());
        assertEquals(List.of(stick), world.findByName("老伙计"), "改完还能按新名字找到");
        assertTrue(world.findByName("木棍").isEmpty(), "旧名字不再命中");
    }

    @Test
    void renameRejectsHashInName() {
        World world = new World();
        Entity stick = world.createEntity("木棍", "item/stick");

        // # 是分隔符，写进名字会让"基础名#id"的解析变歧义
        assertThrows(IllegalArgumentException.class, () -> world.rename(stick, "老#伙计"));
    }

    @Test
    void renameRejectsDashInName() {
        World world = new World();
        Entity stick = world.createEntity("木棍", "item/stick");

        // - 是"物品-目标"的分隔符，名字里不能出现
        assertThrows(IllegalArgumentException.class, () -> world.rename(stick, "老-伙计"));
    }

    @Test
    void renameRejectsBlankName() {
        World world = new World();
        Entity stick = world.createEntity("木棍", "item/stick");

        assertThrows(IllegalArgumentException.class, () -> world.rename(stick, "  "));
    }
}
