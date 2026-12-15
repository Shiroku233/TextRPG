package com.textrpg;

import com.textrpg.app.SaveGame;
import com.textrpg.app.SaveException;
import com.textrpg.app.SaveService;
import com.textrpg.app.Session;
import com.textrpg.core.component.Cell;
import com.textrpg.core.component.Entity;
import com.textrpg.core.model.world.Containers;
import com.textrpg.core.model.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 存档/读档契约。
 */
class SaveLoadTest {

    @TempDir
    Path dir;

    private SaveService service() {
        return new SaveService(dir.resolve("slot1.json"));
    }

    @Test
    void roundTripRestoresWorldState() {
        Session session = new Session(false);
        session.execute("take 木棍");
        session.execute("ignite 木棍");

        SaveService saves = service();
        saves.save(session);

        Session loaded = new Session(false);
        saves.load(loaded);

        assertEquals(session.world().now(), loaded.world().now(), "时钟");
        assertEquals(session.world().cellOf(session.player()), loaded.world().cellOf(loaded.player()));
        assertEquals(session.player().name(), loaded.player().name());

        Entity torch = loaded.world().findByName("火把").get(0);
        assertEquals(Boolean.TRUE, torch.attr("burning"), "状态随存");
        assertEquals(1.0, torch.attr("fire_power", 0.0), 1e-9);
        assertEquals(com.textrpg.core.model.world.Containers.handOf(loaded.world(), loaded.player()),
                loaded.world().parentOf(torch).orElseThrow(),
                "在手上的东西仍然在手上（手部本体容器）");

        World world = loaded.world();
        Entity space = world.locationOf(loaded.player()).orElseThrow();
        assertTrue(world.terrainAt(space, new Cell(0, 4)).isPresent(), "地形仍在格子上");
        assertFalse(world.canWalk(space, new Cell(0, 4)), "地形索引重建：墙仍不可走");
    }

    @Test
    void idsContinueAfterLoad() {
        Session session = new Session(false);
        SaveService saves = service();
        saves.save(session);
        int before = session.snapshot().nextId();

        Session loaded = new Session(false);
        saves.load(loaded);

        Entity e = loaded.world().createEntity("新东西", "item/stone");
        assertTrue(e.id() >= before, "读档后新建实体不能撞号");
    }

    @Test
    void legacyHyphenNamesAreMigratedOnLoad() throws Exception {
        Session session = new Session(false);
        SaveGame good = session.snapshot();

        List<SaveGame.SavedEntity> entities = new ArrayList<>();
        for (SaveGame.SavedEntity e : good.entities()) {
            String name = e.name();
            if (e.id() == good.playerId()) {
                name = "玩家-旧#" + e.id();
            }
            entities.add(new SaveGame.SavedEntity(e.id(), e.prototype(), name, e.attrs()));
        }
        SaveGame legacy = new SaveGame(good.schemaVersion(), good.gameVersion(), good.time(),
                good.playerId(), good.nextId(), good.nextTerrainId(), good.aiNextAt(),
                entities, good.parents(), good.cells());

        SaveService saves = service();
        saves.write(legacy);

        Session loaded = new Session(false);
        saves.load(loaded);

        assertTrue(loaded.player().name().startsWith("玩家－旧#"), loaded.player().name());
        assertTrue(loaded.world().getAllEntity().stream().noneMatch(e -> e.name().contains("-")),
                "读档后不应再有 ASCII 连字符名字");
    }

    @Test
    void legacySchemaOneSaveGetsBodyContainersAndEquipmentMigration() throws Exception {
        Session session = new Session(false, 42L);
        session.execute("take 木棍");
        Entity player = session.player();
        Entity stick = session.world().findByName("木棍").get(0);
        Entity bag = session.world().findByName("背包").get(0);

        SaveGame good = session.snapshot();
        Set<Integer> bodyIds = new HashSet<>();
        for (SaveGame.SavedEntity e : good.entities()) {
            if (e.prototype().startsWith("body/")) bodyIds.add(e.id());
        }

        List<SaveGame.SavedEntity> entities = new ArrayList<>();
        for (SaveGame.SavedEntity e : good.entities()) {
            if (bodyIds.contains(e.id())) continue;
            Map<String, Object> attrs = new LinkedHashMap<>(e.attrs());
            // 模拟旧档：没有本体容器相关属性，手部/背包用旧 slot 语义。
            attrs.remove("body_container");
            attrs.remove("body_capacity");
            if (e.id() == stick.id()) {
                attrs.remove("equipped");
                attrs.put("slot", "hand");
            }
            if (e.id() == bag.id()) {
                attrs.remove("equipped");
                attrs.put("slot", "worn");
            }
            entities.add(new SaveGame.SavedEntity(e.id(), e.prototype(), e.name(), attrs));
        }

        List<SaveGame.SavedLink> parents = new ArrayList<>();
        for (SaveGame.SavedLink link : good.parents()) {
            if (bodyIds.contains(link.child()) || bodyIds.contains(link.parent())) {
                if (link.child() == stick.id()) {
                    parents.add(new SaveGame.SavedLink(stick.id(), player.id()));
                }
                continue;
            }
            parents.add(link);
        }

        SaveGame legacy = new SaveGame(1, good.gameVersion(), good.time(), good.playerId(),
                good.nextId(), good.nextTerrainId(), good.aiNextAt(),
                entities, parents, good.cells(), 0L);

        SaveService saves = service();
        saves.write(legacy);
        // 真正的 v1 存档里没有 worldSeed 字段；验证缺失字段按默认值处理。
        Path path = dir.resolve("slot1.json");
        String json = Files.readString(path);
        Files.writeString(path, json.replaceFirst(",\\s*\"worldSeed\"\\s*:\\s*-?\\d+", ""));

        Session loaded = new Session(false);
        saves.load(loaded);

        Entity loadedStick = loaded.world().findByName("木棍").get(0);
        Entity loadedBag = loaded.world().findByName("背包").get(0);
        Entity loadedHand = Containers.handOf(loaded.world(), loaded.player());
        assertEquals(loadedHand, loaded.world().parentOf(loadedStick).orElseThrow(),
                "旧档直接挂在玩家身上的物品应迁入手部容器");
        assertTrue(Boolean.TRUE.equals(loadedBag.attr("equipped")),
                "旧档 worn 背包应升级为已装备");
        assertEquals(loaded.player(), loaded.world().parentOf(loadedBag).orElseThrow());
        assertTrue(loaded.world().findByPrototype("body/hand").size() >= 1,
                "旧档应补建本体容器");
    }

    @Test
    void aiScheduleSurvivesRoundTrip() {
        Session session = new Session(true);
        session.execute("wait");

        SaveService saves = service();
        saves.save(session);

        Session loaded = new Session(true);
        saves.load(loaded);

        assertEquals(session.snapshot().aiNextAt(), loaded.snapshot().aiNextAt(),
                "AI 排期应当原样恢复");
    }

    @Test
    void missingSaveIsReported() {
        SaveException ex = assertThrows(SaveException.class, () -> service().read());
        assertTrue(ex.getMessage().contains("没有存档"), ex.getMessage());
    }

    @Test
    void corruptSaveIsReportedAndFileKept() throws Exception {
        Path path = dir.resolve("slot1.json");
        Files.writeString(path, "{ this is not json");

        SaveException ex = assertThrows(SaveException.class, () -> service().read());

        assertTrue(ex.getMessage().contains("存档损坏"), ex.getMessage());
        assertEquals("{ this is not json", Files.readString(path), "坏档不能被悄悄覆盖");
    }

    @Test
    void versionMismatchIsRejected() {
        Session session = new Session(false);
        SaveGame good = session.snapshot();
        SaveGame future = new SaveGame(99, good.gameVersion(), good.time(), good.playerId(),
                good.nextId(), good.nextTerrainId(), good.aiNextAt(),
                good.entities(), good.parents(), good.cells());

        SaveService saves = service();
        saves.write(future);

        SaveException ex = assertThrows(SaveException.class, saves::read);
        assertTrue(ex.getMessage().contains("不兼容"), ex.getMessage());
    }

    @Test
    void unknownPrototypeInSaveIsRejected() {
        Session session = new Session(false);
        SaveGame good = session.snapshot();
        var broken = new java.util.ArrayList<>(good.entities());
        broken.add(new SaveGame.SavedEntity(99999, "no/such-prototype", "坏东西", java.util.Map.of()));
        SaveGame bad = new SaveGame(good.schemaVersion(), good.gameVersion(), good.time(),
                good.playerId(), good.nextId(), good.nextTerrainId(), good.aiNextAt(),
                broken, good.parents(), good.cells());

        SaveService saves = service();
        saves.write(bad);

        Session loaded = new Session(false);
        SaveException ex = assertThrows(SaveException.class, () -> saves.load(loaded));
        assertTrue(ex.getMessage().contains("原型不存在"), ex.getMessage());
    }
}
