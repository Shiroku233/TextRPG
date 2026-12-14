package com.textrpg;

import com.textrpg.app.SaveService;
import com.textrpg.app.Session;
import com.textrpg.core.component.Cell;
import com.textrpg.core.component.Entity;
import com.textrpg.core.content.catalog.GoalCatalog;
import com.textrpg.core.content.load.TemplateLoader;
import com.textrpg.core.model.world.World;
import com.textrpg.web.Viewport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 里程碑：goals.yaml → 条件判断 → 玩家身上的完成标记 → 界面/存档。
 */
class GoalTest {

    private static Session.GoalState goal(Session session, String id) {
        return session.goalStates().stream()
                .filter(g -> g.id().equals(id))
                .findFirst().orElseThrow();
    }

    private static boolean done(Session session, String id) {
        return goal(session, id).done();
    }

    @Test
    void catalogLoadsTheMilestones() {
        GoalCatalog catalog = TemplateLoader.load().goals();

        assertEquals(List.of("first_item", "make_fire", "catch_fish",
                        "eat_cooked_fish", "fell_tree", "lose_wolf"),
                catalog.all().stream().map(GoalCatalog.Goal::id).toList());
        assertTrue(catalog.all().stream().allMatch(g -> !g.title().isBlank()));
    }

    @Test
    void takingAnItemCompletesTheFirstMilestone() {
        Session session = new Session(false);
        assertFalse(done(session, "first_item"));

        session.execute("take 木棍");

        assertTrue(done(session, "first_item"));
        assertTrue(session.player().hasAttr("goal_first_item"));

        List<Session.GoalState> newly = session.drainNewlyCompletedGoals();
        assertEquals(List.of("first_item"),
                newly.stream().map(Session.GoalState::id).toList());
        assertTrue(session.drainNewlyCompletedGoals().isEmpty(), "同一条只通知一次");
    }

    @Test
    void baggingAnItemAlsoCounts() {
        Session session = new Session(false);

        session.execute("bag 木棍");

        assertTrue(done(session, "first_item"), "直接塞进背包也算拿到东西");
    }

    @Test
    void fireFishTreeAndWolfMilestonesAreDetected() {
        Session fire = new Session(false);
        fire.execute("ignite 木棍");
        assertTrue(done(fire, "make_fire"));

        Session fishing = new Session(false);
        Entity fish = fishing.world().createEntity("鱼", "item/fish");
        fishing.world().move(fish, fishing.player());
        fishing.execute("wait");
        assertTrue(done(fishing, "catch_fish"));

        Session tree = new Session(false);
        World world = tree.world();
        Entity space = world.locationOf(tree.player()).orElseThrow();
        Entity stump = world.createEntity("树桩", "terrain/stump");
        stump.setAttr("terrain", true);
        stump.setAttr("passable", true);
        world.move(stump, space, new Cell(1, 1));
        tree.execute("wait");
        assertTrue(done(tree, "fell_tree"));

        Session wolf = new Session(false);
        wolf.world().findByName("狼").get(0).setAttr("alert", true);
        wolf.execute("wait");
        assertTrue(done(wolf, "lose_wolf"));
    }

    @Test
    void eatingCookedFishCompletesItsMilestone() {
        Session session = new Session(false);
        Entity fish = session.world().createEntity("烤鱼", "item/cooked_fish");
        fish.setAttr("mass", 0.25);
        fish.setAttr("nutrition", 4.0);
        session.world().move(fish, session.player());

        session.execute("eat 烤鱼");

        assertTrue(done(session, "eat_cooked_fish"));
        assertTrue(session.player().hasAttr("ate_cooked_fish"));
    }

    @Test
    void completedMilestonesStayCompletedEvenIfTheWorldChangesBack() {
        Session session = new Session(false);
        session.execute("take 木棍");
        assertTrue(done(session, "first_item"));

        session.execute("drop 木棍");

        assertTrue(done(session, "first_item"), "打勾后不会因为把东西放下而取消");
    }

    @Test
    void milestonesSurviveSaveAndLoad(@TempDir Path dir) {
        Session session = new Session(false);
        session.execute("take 木棍");

        SaveService saves = new SaveService(dir.resolve("slot1.json"));
        saves.save(session);

        Session loaded = new Session(false);
        saves.load(loaded);

        assertTrue(done(loaded, "first_item"));
        assertTrue(loaded.goalStates().stream().anyMatch(g -> g.id().equals("make_fire") && !g.done()));
    }

    @Test
    void viewportCarriesGoalStates() {
        Session session = new Session(false);
        session.execute("take 木棍");

        Map<String, Object> view = Viewport.build(
                session.world(), session.player(), session.commandDefs(),
                session.statuses(), session.symbols(), session.goalStates());

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> goals = (List<Map<String, Object>>) view.get("goals");
        assertEquals(6, goals.size());
        assertTrue(goals.stream().anyMatch(g ->
                "first_item".equals(g.get("id")) && Boolean.TRUE.equals(g.get("done"))));
    }
}
