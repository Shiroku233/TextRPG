package com.textrpg;

import com.textrpg.core.content.base.ContentException;
import com.textrpg.core.content.catalog.ActionCatalog;
import com.textrpg.core.content.catalog.AiCatalog;
import com.textrpg.core.content.load.TemplateLoader;
import com.textrpg.core.engine.AiDirector;
import com.textrpg.core.component.Cell;
import com.textrpg.core.component.Entity;
import com.textrpg.core.component.Intent;
import com.textrpg.core.model.world.World;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 声明式 AI 配置的规范性与运行时语义。
 */
class AiConfigTest {

    private static final ActionCatalog ACTIONS =
            ActionCatalog.load("/content/template/actions.yaml");

    private static void load(String resource) {
        AiCatalog.load(resource, ACTIONS);
    }

    @Test
    void ruleBindIsVisibleToWhenAndDo() {
        World world = new World();
        Entity room = world.createEntity("房间", "place/room");
        room.setAttr("grid_width", 8);
        room.setAttr("grid_height", 8);

        Entity goblin = world.createEntity("哥布林", "goblin");
        goblin.setAttr("hp", 10);
        goblin.setAttr("faction", "monster");
        world.move(goblin, room, new Cell(2, 2));

        Entity player = world.createEntity("玩家", "player");
        player.setAttr("hp", 20);
        player.setAttr("faction", "human");
        world.move(player, room, new Cell(2, 3));

        AiDirector director = new AiDirector(
                AiCatalog.load("/content/ai-test-rulebind.yaml", ACTIONS),
                TemplateLoader.load().capabilities(), new Random(1));
        Intent intent = director.decide(world, goblin).orElseThrow();

        assertEquals("attack", intent.action());
        assertEquals(player, intent.target());
    }

    @Test
    void intentTemplateCanCarryLiteralQuantity() {
        World world = new World();
        Entity room = world.createEntity("房间", "place/room");
        room.setAttr("grid_width", 8);
        room.setAttr("grid_height", 8);

        Entity goblin = world.createEntity("哥布林", "goblin");
        goblin.setAttr("hp", 10);
        goblin.setAttr("faction", "monster");
        world.move(goblin, room, new Cell(2, 2));

        Entity stone = world.createEntity("石子", "item/stone");
        stone.setAttr("mass", 0.1);
        world.move(stone, goblin);   // 没有本体容器时，直接挂在身上的物品视为携带

        AiDirector director = new AiDirector(
                AiCatalog.load("/content/ai-test-literal-quantity.yaml", ACTIONS),
                TemplateLoader.load().capabilities(), new Random(1));
        Intent intent = director.decide(world, goblin).orElseThrow();

        assertEquals("drop", intent.action());
        assertEquals(stone, intent.target());
        assertEquals(1, ((Number) intent.arg("amount")).intValue());
    }

    @Test
    void unboundVariableInWhenIsRejectedAtLoad() {
        ContentException ex = assertThrows(ContentException.class,
                () -> load("/content/ai-bad-unknown-var.yaml"));
        assertTrue(ex.getMessage().contains("未绑定"), ex.getMessage());
    }

    @Test
    void unknownQueryFieldIsRejectedAtLoad() {
        ContentException ex = assertThrows(ContentException.class,
                () -> load("/content/ai-bad-query-field.yaml"));
        assertTrue(ex.getMessage().contains("结构错误") || ex.getMessage().contains("scope"),
                ex.getMessage());
    }

    @Test
    void ruleBindCannotShadowProfileBind() {
        ContentException ex = assertThrows(ContentException.class,
                () -> load("/content/ai-bad-shadow.yaml"));
        assertTrue(ex.getMessage().contains("重复") || ex.getMessage().contains("遮蔽"),
                ex.getMessage());
    }

    @Test
    void legacyTargetFieldIsRejectedAtLoad() {
        ContentException ex = assertThrows(ContentException.class,
                () -> load("/content/ai-bad-old-target.yaml"));
        assertTrue(ex.getMessage() != null && !ex.getMessage().isBlank());
    }
}
