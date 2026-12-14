package com.textrpg;

import com.textrpg.core.component.Cell;
import com.textrpg.core.component.Intent;
import com.textrpg.core.content.base.ContentException;
import com.textrpg.core.content.catalog.PrototypeCatalog;
import com.textrpg.core.content.load.TerrainLoader;
import com.textrpg.app.Session;
import com.textrpg.core.model.world.World;
import com.textrpg.core.component.Entity;
import com.textrpg.core.engine.RuleEngine;
import com.textrpg.core.model.rule.RuleLoader;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 地形：一格一个地形实体，地形是容器。
 * <p>
 * 墙不可进；树、水、草丛可以进，但会给进入者上状态。
 */
class TerrainTest {

    @Test
    void wallsAreTheOnlyImpassableTerrain() {
        Session session = new Session();
        World world = session.world();
        Entity space = world.locationOf(session.player()).orElseThrow();

        assertFalse(world.canWalk(space, new Cell(0, 4)), "墙");
        assertTrue(world.canWalk(space, new Cell(3, 4)), "普通地面");
        assertTrue(world.canWalk(space, new Cell(3, 15)), "树下可以站");
        assertTrue(world.canWalk(space, new Cell(14, 11)), "水可以进（会溺水）");
    }

    @Test
    void terrainIsAnEntityWithACell() {
        Session session = new Session();
        World world = session.world();
        Entity space = world.locationOf(session.player()).orElseThrow();

        Entity wall = world.terrainAt(space, new Cell(0, 4)).orElseThrow();
        assertEquals("terrain/wall", wall.prototype());
        assertEquals(new Cell(0, 4), world.cellOf(wall).orElseThrow());
        assertTrue(world.terrainAt(space, new Cell(3, 4)).isEmpty(), "普通地面没有实体");
    }

    @Test
    void walkingIntoAWallIsExplained() {
        Session session = new Session();

        // 玩家 (3,4) → 北走三步到 (3,1)，再往北是围墙
        session.execute("move 北");
        session.execute("move 北");
        session.execute("move 北");
        List<String> blocked = session.execute("move 北");

        assertEquals(List.of("[叙述] 那边走不过去"), blocked);
    }

    @Test
    void enteringGrassPutsYouInGrass() {
        Session session = new Session();
        World world = session.world();
        Entity space = world.locationOf(session.player()).orElseThrow();

        // 直接放到草丛上，再走一步触发"进入"
        world.move(session.player(), space, new Cell(1, 8));
        session.execute("move 东");   // (2,8) 还是草丛

        assertTrue(session.player().hasAttr("in_grass"), session.player().attrs().toString());
    }

    @Test
    void forageNeedsGrass() {
        Session session = new Session();
        World world = session.world();

        // 站在空地上采不到东西
        assertEquals(List.of("[提示] 条件不满足"), session.execute("forage"));

        // 站到草丛里就能采
        Entity space = world.locationOf(session.player()).orElseThrow();
        world.move(session.player(), space, new Cell(1, 8));
        world.setEntityAttr(session.player(), "in_grass", true);
        session.execute("forage");

        assertFalse(session.world().findByName("野果").isEmpty(), "草丛里能采到野果");
    }

    @Test
    void aCellWithTerrainCannotTakeASecondTerrain() {
        Session session = new Session();
        World world = session.world();
        Entity space = world.locationOf(session.player()).orElseThrow();
        Entity first = world.terrainAt(space, new Cell(0, 4)).orElseThrow();

        Entity second = world.createEntity("另一面墙", "terrain/wall");
        second.setAttr("terrain", true);
        assertThrows(IllegalArgumentException.class,
                () -> world.move(second, space, new Cell(0, 4)),
                "一格只能有一个地形");
        assertEquals(first, world.terrainAt(space, new Cell(0, 4)).orElseThrow());
    }

    @Test
    void legendMustCoverEveryChar() {
        World world = new World();
        PrototypeCatalog prototypes = PrototypeCatalog.load("/content/template/prototypes.yaml");

        assertThrows(ContentException.class,
                () -> TerrainLoader.load(world, "/content/bad-legend.yaml", prototypes));
    }

    @Test
    void raggedMapIsRejected() {
        World world = new World();
        PrototypeCatalog prototypes = PrototypeCatalog.load("/content/template/prototypes.yaml");

        assertThrows(ContentException.class,
                () -> TerrainLoader.load(world, "/content/short-map.yaml", prototypes),
                "每行宽度必须一致");
    }

    @Test
    void terrainIndexFollowsMovesAndDestroy() {
        Session session = new Session();
        World world = session.world();
        Entity space = world.locationOf(session.player()).orElseThrow();

        Entity wall = world.terrainAt(space, new Cell(0, 4)).orElseThrow();
        world.move(wall, space, new Cell(1, 4));

        assertTrue(world.terrainAt(space, new Cell(0, 4)).isEmpty(), "旧格清空");
        assertEquals(wall, world.terrainAt(space, new Cell(1, 4)).orElseThrow());

        world.destroyEntity(wall);
        assertTrue(world.terrainAt(space, new Cell(1, 4)).isEmpty(), "销毁后从索引移除");
    }

    @Test
    void jumpingMoreThanOneCellIsRejected() {
        World world = TestWorld.room();
        Entity player = world.createEntity("玩家", "player");
        TestWorld.place(world, player, 1, 1);

        RuleEngine engine = new RuleEngine(RuleLoader.loadSet("/rules/index.yaml"),
                com.textrpg.core.content.load.TemplateLoader.load().capabilities());
        Intent intent = new Intent(player, null, "move", null,
                java.util.Map.of("dx", 3.0, "dy", 0.0));

        assertFalse(engine.handle(world, intent).isOk(), "一步最多一格");
    }
}
