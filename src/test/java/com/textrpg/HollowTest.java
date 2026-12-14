package com.textrpg;

import com.textrpg.app.Session;
import com.textrpg.core.component.Cell;
import com.textrpg.core.component.Change;
import com.textrpg.core.component.Entity;
import com.textrpg.core.component.Intent;
import com.textrpg.core.content.catalog.AiCatalog;
import com.textrpg.core.content.load.TemplateLoader;
import com.textrpg.core.engine.AiDirector;
import com.textrpg.core.engine.HandleResult;
import com.textrpg.core.engine.RuleEngine;
import com.textrpg.core.model.rule.RuleLoader;
import com.textrpg.core.model.world.World;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * S5：树洞躲藏。
 */
class HollowTest {

    private static Session sessionWithHollow() {
        Session session = new Session(false);
        World world = session.world();
        Entity space = world.locationOf(session.player()).orElseThrow();

        Entity tree = world.createEntity("试炼老树", "terrain/tree");
        tree.setAttr("terrain", true);
        tree.setAttr("passable", true);
        tree.setAttr("hollow", true);
        world.move(tree, space, new Cell(4, 4));
        return session;
    }

    @Test
    void enterAndLeaveTheHollow() {
        Session session = sessionWithHollow();
        World world = session.world();

        session.execute("enter " + session.world().findByName("试炼老树").get(0).name());

        Entity parent = world.parentOf(session.player()).orElseThrow();
        assertEquals("树洞", parent.attr("slot_name"), "应当进入树洞槽");

        session.execute("move 西");

        assertEquals(world.locationOf(session.player()).orElseThrow(),
                world.parentOf(session.player()).orElseThrow(),
                "出来以后应当直接挂在空间下");
    }

    @Test
    void cannotAttackWhileHidden() {
        Session session = sessionWithHollow();
        Entity goblin = session.world().findByPrototype("goblin").get(0);

        session.execute("enter " + session.world().findByName("试炼老树").get(0).name());
        List<String> lines = session.execute("attack " + goblin.name());

        assertTrue(lines.stream().anyMatch(l -> l.contains("提示")), lines.toString());
    }

    @Test
    void wolfCannotLockOntoAHiddenPlayer() {
        World world = new World();
        Entity room = world.createEntity("房间", "place/room");
        room.setAttr("grid_width", 12);
        room.setAttr("grid_height", 12);

        Entity player = world.createEntity("玩家", "player");
        player.setAttr("hp", 20);
        player.setAttr("faction", "human");
        world.move(player, room, new Cell(3, 3));

        Entity tree = world.createEntity("老树", "terrain/tree");
        tree.setAttr("terrain", true);
        tree.setAttr("passable", true);
        tree.setAttr("hollow", true);
        world.move(tree, room, new Cell(4, 3));
        world.move(player, world.slotOf(tree, "树洞"));

        Entity wolf = world.createEntity("狼", "wolf");
        wolf.setAttr("hp", 8);
        wolf.setAttr("faction", "monster");
        wolf.setAttr("scent_attracted", true);
        wolf.setAttr("hunting", true);
        wolf.setAttr("prey_id", player.id());
        world.move(wolf, room, new Cell(6, 3));

        AiDirector director = new AiDirector(AiCatalog.load("/content/template/ai.yaml"),
                TemplateLoader.load().capabilities(), new Random(1));
        director.register(world);

        Intent intent = director.decide(world, wolf).orElseThrow();

        assertEquals("alert", intent.action(), "看不到猎物就转警惕");
    }

    @Test
    void hiddenTargetCannotBeAttackedByRules() {
        World world = new World();
        Entity room = world.createEntity("房间", "place/room");
        room.setAttr("grid_width", 12);
        room.setAttr("grid_height", 12);

        Entity tree = world.createEntity("老树", "terrain/tree");
        tree.setAttr("terrain", true);
        tree.setAttr("passable", true);
        world.move(tree, room, new Cell(4, 4));

        Entity player = world.createEntity("玩家", "player");
        player.setAttr("hp", 20);
        world.move(player, world.slotOf(tree, "树洞"));

        Entity goblin = world.createEntity("哥布林", "goblin");
        goblin.setAttr("hp", 10);
        goblin.setAttr("strength", 4);
        goblin.setAttr("faction", "monster");
        world.move(goblin, room, new Cell(4, 3));

        RuleEngine engine = new RuleEngine(RuleLoader.loadSet("/rules/index.yaml"),
                TemplateLoader.load().capabilities(), 1L);
        HandleResult result = engine.handle(world,
                new Intent(goblin, null, "attack", player));

        assertTrue(result.changes().stream().noneMatch(c ->
                        c instanceof Change.AddAttr a && "hp".equals(a.key())),
                "隔着树洞不该掉血：" + result.changes());
    }
}
