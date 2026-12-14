package com.textrpg.app;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * 存档的读写：单存档位、JSON、先写临时文件再原子替换。
 * <p>
 * 原子替换的含义：写到一半断电/崩溃，旧存档不受影响。
 */
public final class SaveService {

    public static final int SCHEMA_VERSION = 1;
    public static final String GAME_VERSION = BuildInfo.VERSION;

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .enable(SerializationFeature.INDENT_OUTPUT);

    /** 旧版本把存档放在"运行目录/saves/slot1.json"。 */
    private static final Path LEGACY_PATH = Path.of("saves", "slot1.json");

    private final Path path;

    /**
     * 默认存档位：用户目录下的 .textrpg/saves/slot1.json。
     * <p>
     * 不能再用"当前工作目录"：双击 jar、从别的目录启动时，工作目录是不确定的。
     * 可用系统属性 {@code -Dtextrpg.save=...} 覆盖（测试/便携用途）。
     */
    public static Path defaultPath() {
        String override = System.getProperty("textrpg.save");
        if (override != null && !override.isBlank()) {
            return Path.of(override);
        }
        return Path.of(System.getProperty("user.home"), ".textrpg", "saves", "slot1.json");
    }

    /** 默认存档位；启动时顺手把旧的"运行目录/saves/slot1.json"复制过来。 */
    public SaveService() {
        this(defaultPath());
        migrateLegacy(LEGACY_PATH, path);
    }

    /**
     * 把旧存档复制到新位置（仅当新位置没有文件时）。
     * <p>
     * 不删除旧文件；迁移失败不应该阻止启动，所以异常只打印到 stderr。
     */
    static void migrateLegacy(Path legacy, Path target) {
        try {
            if (Files.exists(target) || !Files.isRegularFile(legacy)) return;

            Path absoluteTarget = target.toAbsolutePath();
            if (legacy.toAbsolutePath().normalize().equals(absoluteTarget.normalize())) return;

            Path dir = absoluteTarget.getParent();
            if (dir != null) Files.createDirectories(dir);
            Files.copy(legacy, absoluteTarget, StandardCopyOption.REPLACE_EXISTING);
            System.err.println("已把旧存档迁移到: " + absoluteTarget);
        } catch (IOException ex) {
            System.err.println("旧存档迁移失败: " + ex.getMessage());
        }
    }

    public SaveService(Path path) {
        this.path = path;
    }

    public Path path() {
        return path;
    }

    public boolean exists() {
        return Files.isRegularFile(path);
    }

    /** 保存当前会话。 */
    public void save(Session session) {
        write(session.snapshot());
    }

    /** 读档并恢复到会话。 */
    public void load(Session session) {
        session.restore(read());
    }

    /** 写文件：临时文件 + 原子替换；目录不存在时自动创建。 */
    public void write(SaveGame game) {
        try {
            Path absolute = path.toAbsolutePath();
            Path dir = absolute.getParent();
            if (dir != null) Files.createDirectories(dir);

            Path tmp = absolute.resolveSibling(absolute.getFileName() + ".tmp");
            MAPPER.writeValue(tmp.toFile(), game);

            try {
                Files.move(tmp, absolute,
                        StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(tmp, absolute, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException ex) {
            throw new SaveException("保存失败: " + ex.getMessage(), ex);
        }
    }

    /** 读文件并做最基本的校验。 */
    public SaveGame read() {
        if (!exists()) {
            throw new SaveException("没有存档");
        }

        SaveGame game;
        try {
            game = MAPPER.readValue(path.toFile(), SaveGame.class);
        } catch (JsonProcessingException ex) {
            throw new SaveException("存档损坏: " + ex.getOriginalMessage(), ex);
        } catch (IOException ex) {
            throw new SaveException("读取存档失败: " + ex.getMessage(), ex);
        }

        if (game == null) {
            throw new SaveException("存档是空的");
        }
        if (game.schemaVersion() != SCHEMA_VERSION) {
            throw new SaveException("存档版本不兼容（存档 " + game.schemaVersion()
                    + "，当前 " + SCHEMA_VERSION + "）");
        }
        if (game.entities() == null || game.entities().isEmpty()) {
            throw new SaveException("存档里没有实体");
        }
        return game;
    }
}
