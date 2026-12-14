package com.textrpg;

import com.textrpg.core.component.Cell;
import com.textrpg.core.component.Change;
import com.textrpg.core.component.Entity;
import com.textrpg.core.component.Intent;
import com.textrpg.core.content.load.TemplateLoader;
import com.textrpg.core.engine.HandleResult;
import com.textrpg.core.engine.RuleEngine;
import com.textrpg.core.model.rule.RuleLoader;
import com.textrpg.core.model.world.World;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * S2：火势与烹饪。
 * <p>
 * "有火"和"火够大"必须分开：点燃的木棍（火把）1、点燃的木头（柴火）3，烤鱼需要 2。
 */
class CookingTest {

    private static World world() {
        World world = new World();
        Entity room = world.createEntity("空地", "place/room");
        room.setAttr("grid_width", 6);
        room.setAttr("grid_height", 6);

        Entity player = world.createEntity("玩家", "player");
        world.move(player, room, new Cell(2, 2));

        Entity fish = world.createEntity("鱼", "item/fish");
        fish.setAttr("raw", true);                 // 原型默认值在引擎测试里不会自动应用
        fish.setAttr("cook_to", "item/cooked_fish");
        world.move(fish, player);
        return world;
    }

    private static Entity player(World world) {
        return world.findByPrototype("player").get(0);
    }

    private static Entity fish(World world) {
        return world.findByPrototype("item/fish").get(0);
    }

    private static Entity fire(World world, String prototype, double power) {
        Entity room = world.findByName("空地").get(0);
        Entity fire = world.createEntity("火", prototype);
        fire.setAttr("burning", true);
        fire.setAttr("fire_power", power);
        world.move(fire, room, new Cell(3, 2));
        return fire;
    }

    private static HandleResult cook(World world) {
        Entity player = player(world);
        RuleEngine engine = new RuleEngine(RuleLoader.load("/rules/fire.yaml"),
                TemplateLoader.load().capabilities(), 1L);
        return engine.handle(world, new Intent(player, fish(world), "cook", null));
    }

    @Test
    void campfireHeatCooksTheFish() {
        World world = world();
        fire(world, "item/wood", 3);

        HandleResult result = cook(world);

        assertTrue(result.changes().stream().anyMatch(c ->
                        c instanceof Change.CreateEntity e && "item/cooked_fish".equals(e.prototype())),
                "火势 3 应当能烤熟：" + result.changes());
        assertTrue(result.changes().stream().anyMatch(c ->
                        c instanceof Change.Destroy d && d.target() == fish(world)),
                "生的鱼应当被消耗掉");
    }

    @Test
    void torchIsTooWeakToCook() {
        World world = world();
        fire(world, "item/stick", 1);

        HandleResult result = cook(world);

        assertFalse(result.changes().stream().anyMatch(c -> c instanceof Change.CreateEntity),
                "火把只有 1 的火势，烤不熟");
        assertTrue(result.changes().stream().anyMatch(c ->
                        c instanceof Change.Narrate n && n.text().contains("火太小")),
                result.changes().toString());
    }

    @Test
    void unlitFireDoesNotCount() {
        World world = world();
        Entity wood = fire(world, "item/wood", 3);
        wood.setAttr("burning", false);

        HandleResult result = cook(world);

        assertTrue(result.changes().stream().anyMatch(c ->
                        c instanceof Change.Narrate n && n.text().contains("火太小")),
                "没点着的木头不算火：" + result.changes());
    }
}
