package com.textrpg.content;

import com.fasterxml.jackson.core.JsonLocation;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.textrpg.component.Entity;
import com.textrpg.game.World;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 内容的唯一入口：把外部文件变成世界里的对象。
 * <p>
 * 它按固定顺序做四件事，顺序不能乱：
 * <ol>
 *   <li>定位资源（classpath）</li>
 *   <li>反序列化 —— 管"结构对不对"，错误带真实行号</li>
 *   <li>语义校验 —— 管"内容说不说得通"，只能给条目序号</li>
 *   <li>归一化 —— 管"类型与内部约定一致"（数值必须是 double）</li>
 * </ol>
 * <p>
 * 它<b>不做</b>：不判断游戏规则、不决定数值平衡、不跳过坏数据。
 * 坏数据必须显式失败 —— 一个"缺了哥布林"的世界比一个启动失败的世界难查得多。
 */
public final class ContentLoader {

    private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory());
    private static final TypeReference<List<EntitySpec>> ENTITY_LIST = new TypeReference<>() {};

    private ContentLoader() {}

    /**
     * 从 classpath 资源加载初始实体，并放进给定的世界。
     *
     * @param resource 以 / 开头的 classpath 路径，例如 {@code /content/entities.yaml}
     * @return 本次创建的实体，按文件顺序
     */
    public static List<Entity> loadEntities(World world, String resource) {
        List<EntitySpec> specs = readSpecs(resource);

        List<Entity> created = new ArrayList<>(specs.size());
        for (int i = 0; i < specs.size(); i++) {
            EntitySpec spec = specs.get(i);
            validate(resource, i, spec);

            Entity e = world.createEntity(spec.name(), spec.prototype());
            applyAttrs(resource, i, e, spec.attrs());
            created.add(e);
        }
        return created;
    }

    private static List<EntitySpec> readSpecs(String resource) {
        try (InputStream in = ContentLoader.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new ContentException(resource, 0, "资源不存在（检查路径与 resources 目录）");
            }
            return YAML.readValue(in, ENTITY_LIST);
        } catch (JsonProcessingException ex) {
            // 解析错误：Jackson 能给出真实行号
            JsonLocation loc = ex.getLocation();
            throw new ContentException(resource,
                    loc == null ? 0 : loc.getLineNr(),
                    ex.getOriginalMessage(), ex);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    /** 语义校验：Jackson 只管结构，管不了"这条数据说不说得通"。 */
    private static void validate(String resource, int index, EntitySpec spec) {
        if (spec.prototype() == null || spec.prototype().isBlank()) {
            throw new ContentException(resource, 0, "第 " + (index + 1) + " 条缺少 prototype");
        }
        if (spec.name() == null || spec.name().isBlank()) {
            throw new ContentException(resource, 0, "第 " + (index + 1) + " 条缺少 name");
        }
    }

    /**
     * 写属性。数值必须归一化成 double —— 这是本批最容易踩的坑。
     * <p>
     * Jackson 会把 YAML 里的 {@code 6} 解析成 Integer。直接塞进 Entity 会破坏
     * "数值一律 Double"的约定（第一批 O-08 建立的），读取处会 ClassCastException，
     * 而且报错点离加载点很远。这里统一转掉。
     */
    private static void applyAttrs(String resource, int index, Entity e, Map<String, Object> attrs) {
        for (Map.Entry<String, Object> en : attrs.entrySet()) {
            String key = en.getKey();
            Object value = en.getValue();

            if (value instanceof Number n) {
                e.setAttr(key, n.doubleValue());   // 命中 setAttr(String,double)
            } else if (value == null) {
                throw new ContentException(resource, 0,
                        "第 " + (index + 1) + " 条的属性 " + key + " 值为空");
            } else {
                e.setAttr(key, value);             // 字符串 / 布尔
            }
        }
    }
}
