package com.textrpg.content;

import com.textrpg.component.Entity;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 一条实体数据的解析结果，尚未进入世界。
 * <p>
 * 为什么不直接反序列化成 {@link Entity}：
 * Entity 有 id（由 World 分配，数据里不该写）、有运行时状态（位置、状态），
 * 还要求数值是 Double。这些都不该让外部格式承担，所以中间隔这一层。
 * <p>
 * 字段名必须与 YAML 里的键一致。Jackson 按 record 组件名绑定，不需要注解。
 *
 * @param at 所在空间的显示名；为空表示"不在任何地方"（世界里的孤儿实体）。
 *           允许引用文件里后面才定义的实体，加载器分两趟解析。
 * @param x  格坐标，仅当所在空间有网格时需要
 * @param y  同上
 */
public record EntitySpec(String prototype, String name, String at,
                         Integer x, Integer y, Map<String, Object> attrs) {

    public EntitySpec {
        // YAML 省略 attrs 时 Jackson 传 null，这里兜底成空表。
        // 用 LinkedHashMap 保留 YAML 里的书写顺序；用 unmodifiableMap 而不是 Map.copyOf，
        // 是因为后者遇到 null 值会抛 NPE，而我们希望把"值为空"留到加载器里
        // 报成带条目序号的可读错误。
        attrs = (attrs == null)
                ? Map.of()
                : Collections.unmodifiableMap(new LinkedHashMap<>(attrs));
    }
}
