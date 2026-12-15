package com.textrpg.core.content.load;

import com.fasterxml.jackson.core.JsonLocation;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.textrpg.core.component.Cell;
import com.textrpg.core.component.Entity;
import com.textrpg.core.content.base.ContentException;
import com.textrpg.core.content.base.Yaml;
import com.textrpg.core.content.catalog.PrototypeCatalog;
import com.textrpg.core.model.world.World;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 实例加载器：把 {@code instance.yaml} 变成世界里的实体。
 * <p>
 * 只做四件事，顺序不能乱：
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
public final class InstanceLoader {

    private static final TypeReference<List<EntitySpec>> SPEC_LIST = new TypeReference<>() {};

    private InstanceLoader() {}

    /**
     * 不合并原型、不校验 prototype —— 给只关心"能建实体"的单元测试用。
     */
    public static List<Entity> load(World world, String resource) {
        return load(world, resource, PrototypeCatalog.empty());
    }

    /**
     * 加载实例并放进世界。
     * <p>
     * 属性合并顺序：**模板默认值 → 实例 attrs**。实例只写差异。
     * 原型表非空时，每个实例的 prototype 必须已登记 —— 拼错一个字母
     * 不该变成"属性莫名缺失"，而应当在加载期就报出来。
     *
     * @param prototypes 模板表；传 {@link PrototypeCatalog#empty()} 表示不合并也不校验
     * @return 本次创建的实体，按文件顺序
     */
    public static List<Entity> load(World world, String resource, PrototypeCatalog prototypes) {
        List<EntitySpec> specs = readSpecs(resource);

        List<Entity> created = new ArrayList<>(specs.size());
        for (int i = 0; i < specs.size(); i++) {
            EntitySpec spec = specs.get(i);
            validate(resource, i, spec);

            if (!prototypes.isEmpty() && !prototypes.has(spec.prototype())) {
                throw new ContentException(resource, 0,
                        "第 " + (i + 1) + " 条的 prototype=\"" + spec.prototype()
                                + "\" 没有登记在原型表里（已登记: " + prototypes.keys() + "）");
            }

            Entity e = world.createEntity(spec.name(), spec.prototype());

            Map<String, Object> merged = new LinkedHashMap<>(prototypes.defaults(spec.prototype()));
            merged.putAll(spec.attrs());
            applyAttrs(resource, i, e, merged);

            created.add(e);
        }

        // 生物的本体容器（手/嘴）要在放置物品之前建好：
        // instance.yaml 里可以用 in: 哥布林的手 把东西放进本体容器。
        for (int i = 0; i < created.size(); i++) {
            Entity entity = created.get(i);
            try {
                BodyContainers.ensure(world, entity, prototypes);
            } catch (IllegalArgumentException ex) {
                throw new ContentException(resource, 0,
                        "第 " + (i + 1) + " 条（" + entity.name() + "）: " + ex.getMessage());
            }
        }

        // 分两趟：第一趟建完所有实体，第二趟才放位置。
        // 否则 "at" 引用文件里靠后的实体时会找不到。
        placeAll(world, resource, specs, created);

        return created;
    }

    private static List<EntitySpec> readSpecs(String resource) {
        try (InputStream in = InstanceLoader.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new ContentException(resource, 0, "资源不存在（检查路径与 resources 目录）");
            }
            return Yaml.MAPPER.readValue(in, SPEC_LIST);
        } catch (JsonProcessingException ex) {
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

        boolean hasAt = spec.at() != null && !spec.at().isBlank();
        boolean hasIn = spec.in() != null && !spec.in().isBlank();
        if (hasAt && hasIn) {
            throw new ContentException(resource, 0,
                    "第 " + (index + 1) + " 条不能同时给 at 和 in（空间 or 容器，二选一）");
        }
        if (!hasIn && spec.slot() != null && !spec.slot().isBlank()) {
            throw new ContentException(resource, 0,
                    "第 " + (index + 1) + " 条给了 slot 却没有 in");
        }
    }

    /**
     * 按 {@code at} 把实体放进所在空间，有网格的空间要求给 {@code x}/{@code y}。
     * <p>
     * {@code at} 用的是显示名，所以必须唯一匹配 —— 重名会让"放在哪"变得不确定，
     * 这种含糊必须在加载期报出来，而不是运行时随机落在某一个上。
     * <p>
     * 坐标给不给与"空间有没有网格"必须严格对应：
     * 有网格却不给坐标，东西就无处安放；没有网格却给坐标，坐标是假的。
     * 两种情况都在加载期报错，不留到运行时。
     */
    private static void placeAll(World world, String resource,
                                 List<EntitySpec> specs, List<Entity> created) {
        for (int i = 0; i < specs.size(); i++) {
            EntitySpec spec = specs.get(i);
            Entity entity = created.get(i);
            String at = spec.at();
            String in = spec.in();
            boolean hasAt = at != null && !at.isBlank();
            boolean hasIn = in != null && !in.isBlank();

            // 放进容器/槽：不需要坐标
            if (hasIn) {
                if (spec.x() != null || spec.y() != null) {
                    throw new ContentException(resource, 0,
                            "第 " + (i + 1) + " 条用了 in，不能再给 x/y");
                }

                List<Entity> hits = world.findByName(in);
                if (hits.size() != 1) {
                    throw new ContentException(resource, 0,
                            "第 " + (i + 1) + " 条的 in=\"" + in + "\" 应当唯一匹配一个实体，实际匹配 "
                                    + hits.size() + " 个");
                }

                Entity container = hits.get(0);
                if (container == entity) {
                    throw new ContentException(resource, 0,
                            "第 " + (i + 1) + " 条不能把自己当作容器");
                }

                String slot = spec.slot();
                Entity target = (slot == null || slot.isBlank())
                        ? container
                        : world.slotOf(container, slot.trim());

                world.move(entity, target);
                continue;
            }

            if (!hasAt) {
                if (spec.x() != null || spec.y() != null) {
                    throw new ContentException(resource, 0,
                            "第 " + (i + 1) + " 条没有 at，却给了 x/y");
                }
                continue;
            }

            List<Entity> hits = world.findByName(at);
            if (hits.size() != 1) {
                throw new ContentException(resource, 0,
                        "第 " + (i + 1) + " 条的 at=\"" + at + "\" 应当唯一匹配一个实体，实际匹配 "
                                + hits.size() + " 个");
            }

            Entity space = hits.get(0);
            if (space == entity) {
                throw new ContentException(resource, 0,
                        "第 " + (i + 1) + " 条不能把自己当作所在空间");
            }

            if (world.hasGrid(space)) {
                if (spec.x() == null || spec.y() == null) {
                    throw new ContentException(resource, 0,
                            "第 " + (i + 1) + " 条的 at=\"" + at + "\" 有网格，必须给 x 与 y");
                }
                world.move(entity, space, new Cell(spec.x(), spec.y()));
            } else {
                if (spec.x() != null || spec.y() != null) {
                    throw new ContentException(resource, 0,
                            "第 " + (i + 1) + " 条的 at=\"" + at + "\" 没有网格，不能给 x/y");
                }
                world.move(entity, space);
            }
        }
    }

    /**
     * 写属性。数值必须归一化成 double —— 这是最容易踩的坑。
     * <p>
     * Jackson 会把 YAML 里的 {@code 6} 解析成 Integer。直接塞进 Entity 会破坏
     * "数值一律 Double"的约定，读取处会 ClassCastException，
     * 而且报错点离加载点很远。这里统一转掉。
     */
    private static void applyAttrs(String resource, int index, Entity e, Map<String, Object> attrs) {
        for (Map.Entry<String, Object> en : attrs.entrySet()) {
            String key = en.getKey();
            Object value = en.getValue();

            if (value instanceof Number n) {
                e.setAttr(key, n.doubleValue());
            } else if (value == null) {
                throw new ContentException(resource, 0,
                        "第 " + (index + 1) + " 条的属性 " + key + " 值为空");
            } else {
                e.setAttr(key, value);
            }
        }
    }

    /**
     * 一条实例数据的解析结果，尚未进入世界。
     * <p>
     * 只被本加载器使用，所以做成嵌套 record —— 它是"实例的 YAML 形状"，
     * 不是世界模型的一部分。
     * <p>
     * 为什么不直接反序列化成 {@link Entity}：
     * Entity 有 id（由 World 分配，数据里不该写）、有运行时状态（位置、状态），
     * 还要求数值是 Double。这些都不该让外部格式承担，所以中间隔这一层。
     *
     * @param at 所在空间的显示名；为空表示"不在任何地方"（世界里的孤儿实体）。
     *           允许引用文件里后面才定义的实体，加载器分两趟解析。
     * @param x  格坐标，仅当所在空间有网格时需要
     * @param y  同上
     * @param in 放进哪个容器/地形的名字（与 {@code at} 互斥）；允许引用靠后的实体
     * @param slot 容器的槽名；省略表示直接装进容器本身
     */
    record EntitySpec(String prototype, String name, String at,
                      Integer x, Integer y, String in, String slot,
                      Map<String, Object> attrs) {

        EntitySpec {
            // YAML 省略 attrs 时 Jackson 传 null，这里兜底成空表。
            // 用 LinkedHashMap 保留书写顺序；不用 Map.copyOf，是因为它遇到 null 值会抛 NPE，
            // 而我们希望把"值为空"留到加载器里报成带条目序号的可读错误。
            attrs = (attrs == null)
                    ? Map.of()
                    : Collections.unmodifiableMap(new LinkedHashMap<>(attrs));
        }
    }
}
