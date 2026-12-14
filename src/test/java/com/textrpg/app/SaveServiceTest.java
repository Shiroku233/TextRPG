package com.textrpg.app;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 存档路径与旧存档迁移。 */
class SaveServiceTest {

    @TempDir
    Path dir;

    @Test
    void migrationCopiesLegacySaveToNewLocation() throws Exception {
        Path legacy = dir.resolve("old").resolve("slot1.json");
        Path target = dir.resolve("new").resolve("slot1.json");
        Files.createDirectories(legacy.getParent());
        Files.writeString(legacy, "{\"old\":true}");

        SaveService.migrateLegacy(legacy, target);

        assertTrue(Files.isRegularFile(target));
        assertEquals("{\"old\":true}", Files.readString(target));
        assertTrue(Files.isRegularFile(legacy), "旧文件保留，不删除");
    }

    @Test
    void migrationDoesNotOverwriteAnExistingNewSave() throws Exception {
        Path legacy = dir.resolve("old").resolve("slot1.json");
        Path target = dir.resolve("new").resolve("slot1.json");
        Files.createDirectories(legacy.getParent());
        Files.createDirectories(target.getParent());
        Files.writeString(legacy, "old");
        Files.writeString(target, "new");

        SaveService.migrateLegacy(legacy, target);

        assertEquals("new", Files.readString(target));
    }

    @Test
    void migrationWithoutLegacyIsANoOp() {
        Path legacy = dir.resolve("old").resolve("slot1.json");
        Path target = dir.resolve("new").resolve("slot1.json");

        SaveService.migrateLegacy(legacy, target);

        assertFalse(Files.exists(target));
    }

    @Test
    void defaultPathIsInTheRunDirectory() {
        String before = System.getProperty("textrpg.save");
        try {
            System.clearProperty("textrpg.save");
            assertEquals(Path.of("saves", "slot1.json"), SaveService.defaultPath());
        } finally {
            if (before != null) System.setProperty("textrpg.save", before);
        }
    }

    @Test
    void defaultConstructorCreatesTheSaveDirectory() throws Exception {
        String before = System.getProperty("textrpg.save");
        Path target = dir.resolve("nested").resolve("slot1.json");
        try {
            System.setProperty("textrpg.save", target.toString());
            new SaveService();
            assertTrue(Files.isDirectory(target.getParent()), "第一次运行就应该创建 saves/ 目录");
        } finally {
            if (before == null) System.clearProperty("textrpg.save");
            else System.setProperty("textrpg.save", before);
        }
    }

    @Test
    void backupForResetCopiesTheCurrentSave() throws Exception {
        Path save = dir.resolve("slot1.json");
        Files.writeString(save, "old-save");
        SaveService service = new SaveService(save);

        Path backup = service.backupForReset();

        assertTrue(backup.getFileName().toString().endsWith("slot1.bak.json"), backup.toString());
        assertEquals("old-save", Files.readString(backup));
        assertEquals("old-save", Files.readString(save));
    }

    @Test
    void backupWithoutASaveReturnsNull() {
        SaveService service = new SaveService(dir.resolve("slot1.json"));

        assertEquals(null, service.backupForReset());
    }

    @Test
    void defaultPathCanBeOverriddenForTestsOrPortableUse() {
        String before = System.getProperty("textrpg.save");
        Path override = dir.resolve("portable.json");
        try {
            System.setProperty("textrpg.save", override.toString());
            assertEquals(override, SaveService.defaultPath());
        } finally {
            if (before == null) System.clearProperty("textrpg.save");
            else System.setProperty("textrpg.save", before);
        }
    }
}
