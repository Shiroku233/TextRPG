package com.textrpg;

import com.textrpg.core.model.capability.Capability;
import com.textrpg.core.model.capability.CapabilityDef;
import com.textrpg.core.content.load.TemplateLoader;
import com.textrpg.core.model.capability.CapabilitySet;
import com.textrpg.core.component.Entity;
import com.textrpg.core.component.Intent;
import com.textrpg.core.engine.CapabilityDeriver;
import com.textrpg.core.model.world.World;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 能力推导：从 attributes 到 capability，全部由数据定义驱动。
 * <p>
 * 这组测试同时是"加一种能力不需要改 Java"的证明：
 * IGNITABLE 只是 core.yaml 里的一条，代码里没有任何关于它的分支。
 */
class CapabilityDeriverTest {

    private static CapabilityDeriver deriver() {
        return new CapabilityDeriver(
                TemplateLoader.load().capabilities(), new Random(1));
    }

    @Test
    void fireLifeAndFoodAreDerivedCapabilities() {
        com.textrpg.core.model.world.World world = new com.textrpg.core.model.world.World();
        Entity wood = world.createEntity("木头", "item/wood");
        wood.setAttr("fire_power", 3);
        wood.setAttr("hp", 5);

        CapabilitySet caps = deriver().derive(world,
                new com.textrpg.core.component.Intent(wood, null, "look", null));

        assertTrue(caps.get(wood, "FLAME").isPresent(), "有火势就有 FLAME");
        assertEquals(3.0, param(caps, wood, "FLAME", "power"), 1e-9);
        assertTrue(caps.get(wood, "LIVING").isPresent(), "有 hp 就是活物");
    }

    private static double param(CapabilitySet caps, Entity e, String cap, String p) {
        Capability c = caps.get(e, cap).orElseThrow(() -> new AssertionError("缺少能力 " + cap));
        return ((Number) c.params().get(p)).doubleValue();
    }

    @Test
    void attackComesFromStrength() {
        World world = new World();
        Entity player = world.createEntity("玩家", "player");
        player.setAttr("strength", 6);

        CapabilitySet caps = deriver().derive(world, new Intent(player, null, "attack", null));

        assertTrue(caps.has(player, "ATTACK"));
        assertEquals(6.0, param(caps, player, "ATTACK", "damage"), 1e-9);
    }

    @Test
    void edgeRequiresPositiveSharpness() {
        World world = new World();
        Entity dull = world.createEntity("钝棍", "item/stick");
        dull.setAttr("sharpness", 0);
        Entity sharp = world.createEntity("尖刺", "item/spike");
        sharp.setAttr("sharpness", 3);

        CapabilityDeriver deriver = deriver();
        assertFalse(deriver.derive(world, new Intent(dull, null, "x", null)).has(dull, "EDGE"));
        assertTrue(deriver.derive(world, new Intent(sharp, null, "x", null)).has(sharp, "EDGE"));
    }

    @Test
    void ignitableComesFromIgnitionPoint() {
        World world = new World();
        Entity stick = world.createEntity("木棍", "item/stick");
        stick.setAttr("ignition_point", 300);

        CapabilitySet caps = deriver().derive(world, new Intent(stick, null, "x", null));

        assertTrue(caps.has(stick, "IGNITABLE"), "这条以前写在 Java 分支里，现在是数据");
        assertEquals(300.0, param(caps, stick, "IGNITABLE", "ignitionPoint"), 1e-9);
    }

    @Test
    void targetCapabilitiesAreAlsoDerived() {
        World world = new World();
        Entity player = world.createEntity("玩家", "player");
        player.setAttr("strength", 6);
        Entity stick = world.createEntity("木棍", "item/stick");
        stick.setAttr("ignition_point", 300);

        // 规则里要写 hasCap($target, 'IGNITABLE')，所以 target 也必须推导
        CapabilitySet caps = deriver().derive(world, new Intent(player, null, "ignite", stick));

        assertTrue(caps.has(stick, "IGNITABLE"));
    }

    @Test
    void nullItemAndTargetAreSkipped() {
        World world = new World();
        Entity player = world.createEntity("玩家", "player");
        player.setAttr("strength", 6);

        assertDoesNotThrow(() ->
                deriver().derive(world, new Intent(player, null, "attack", null)));
    }

    @Test
    void everyDefinitionIsAddressable() {
        // 加载器返回的每一条都应该能被推导逻辑消费；这里只验证定义本身完好
        List<CapabilityDef> defs = TemplateLoader.load().capabilities();
        assertTrue(defs.stream().anyMatch(d -> d.key().equals("ATTACK")));
        assertTrue(defs.stream().anyMatch(d -> d.key().equals("EDGE")));
        assertTrue(defs.stream().anyMatch(d -> d.key().equals("IGNITABLE")));
    }

    @Test
    void entityWithoutRelevantAttrsGetsNothing() {
        World world = new World();
        Entity rock = world.createEntity("石头", "item/rock");

        CapabilitySet caps = deriver().derive(world, new Intent(rock, null, "x", null));

        assertFalse(caps.has(rock, "ATTACK"));
        assertFalse(caps.has(rock, "EDGE"));
        assertFalse(caps.has(rock, "IGNITABLE"));
    }
}
