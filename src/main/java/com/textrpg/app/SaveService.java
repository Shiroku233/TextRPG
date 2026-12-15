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

    public static final int SCHEMA_VERSION = 2;
    /** 仍能读取并迁移的最旧存档版本。 */
    public static final int OLDEST_SUPPORTED_SCHEMA = 1;
    public static final String GAME_VERSION = BuildInfo.VERSION;

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .enable(SerializationFeature.INDENT_OUTPUT);

    /** 上一版把存档放到用户目录；现在默认回到运行目录，首次启动时把它接回来。 */
    private static Path oldHomePath() {
        return Path.of(System.getProperty("user.home"), ".textrpg", "saves", "slot1.json");
    }

    private final Path path;

    /**
     * 默认存档位：运行目录下的 saves/slot1.json。
     * <p>
     * 运行目录就是进程的当前目录；随包启动时 start.bat/start.sh 会先切到 jar 所在目录。
     * 第一次运行时由本类自动创建 saves/。
     * 可用系统属性 {@code -Dtextrpg.save=...} 覆盖（测试/便携用途）。
     */
    public static Path defaultPath() {
        String override = System.getProperty("textrpg.save");
        if (override != null && !override.isBlank()) {
            return Path.of(override);
        }
        return Path.of("saves", "slot1.json");
    }

    /** 默认存档位；启动时创建 saves/，并把上一版放在用户目录的存档复制回来。 */
    public SaveService() {
        this(defaultPath());
        ensureParent(path);
        if (System.getProperty("textrpg.save") == null) {
            migrateLegacy(oldHomePath(), path);
        }
    }

    private static void ensureParent(Path file) {
        try {
            Path dir = file.toAbsolutePath().getParent();
            if (dir != null) Files.createDirectories(dir);
        } catch (IOException ex) {
            System.err.println("创建存档目录失败: " + ex.getMessage());
        }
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

    /** 重置前的备份路径：slot1.json → slot1.bak.json。 */
    private Path backupPath() {
        String name = path.getFileName().toString();
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        String ext = dot > 0 ? name.substring(dot) : ".json";
        return path.resolveSibling(base + ".bak" + ext).toAbsolutePath();
    }

    /**
     * 重置前备份当前存档；没有存档时不做事并返回 null。
     * <p>
     * 备份失败会抛 {@link SaveException}——调用方应当取消重置，避免丢档。
     */
    public Path backupForReset() {
        if (!exists()) return null;

        Path backup = backupPath();
        try {
            Path dir = backup.getParent();
            if (dir != null) Files.createDirectories(dir);

            Path tmp = backup.resolveSibling(backup.getFileName() + ".tmp");
            Files.copy(path.toAbsolutePath(), tmp, StandardCopyOption.REPLACE_EXISTING);
            try {
                Files.move(tmp, backup,
                        StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(tmp, backup, StandardCopyOption.REPLACE_EXISTING);
            }
            return backup;
        } catch (IOException ex) {
            throw new SaveException("备份旧存档失败: " + ex.getMessage(), ex);
        }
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
        if (game.schemaVersion() < OLDEST_SUPPORTED_SCHEMA
                || game.schemaVersion() > SCHEMA_VERSION) {
            throw new SaveException("存档版本不兼容（存档 " + game.schemaVersion()
                    + "，当前 " + SCHEMA_VERSION + "）");
        }
        if (game.entities() == null || game.entities().isEmpty()) {
            throw new SaveException("存档里没有实体");
        }
        return game;
    }
}
