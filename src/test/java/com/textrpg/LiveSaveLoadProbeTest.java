package com.textrpg;

import com.textrpg.app.SaveService;
import com.textrpg.app.Session;
import com.textrpg.core.component.Entity;
import com.textrpg.core.model.world.Containers;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 会话存档往返：本体容器、装备状态和背包内容一起保存/恢复。
 */
class LiveSaveLoadProbeTest {

    @TempDir
    Path dir;

    @Test
    void saveLoadKeepsBodyContainersEquipmentAndBagContents() {
        SaveService saves = new SaveService(dir.resolve("slot1.json"));
        Session session = new Session(false, 99L);
        session.execute("take 木棍");
        session.execute("stow 木棍");
        session.execute("unequip 背包");

        Entity bag = session.world().findByName("背包").get(0);
        Entity stick = session.world().findByName("木棍").get(0);
        assertEquals(Containers.handOf(session.world(), session.player()),
                session.world().parentOf(bag).orElseThrow());
        assertFalse(Boolean.TRUE.equals(bag.attr("equipped")));
        saves.save(session);

        Session loaded = new Session(false);
        saves.load(loaded);

        Entity loadedBag = loaded.world().findByName("背包").get(0);
        Entity loadedStick = loaded.world().findByName("木棍").get(0);
        assertFalse(Boolean.TRUE.equals(loadedBag.attr("equipped")));
        assertEquals(Containers.handOf(loaded.world(), loaded.player()),
                loaded.world().parentOf(loadedBag).orElseThrow());
        assertEquals(loadedBag, loaded.world().parentOf(loadedStick).orElseThrow(),
                "背包内容随存档保留");
        loaded.execute("equip 背包");
        assertTrue(Boolean.TRUE.equals(loadedBag.attr("equipped")), "读档后仍可重新装备");
    }
}
