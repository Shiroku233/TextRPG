package com.textrpg.core.content.catalog;

import com.fasterxml.jackson.core.JsonLocation;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.textrpg.core.content.base.Yaml;
import com.textrpg.core.content.base.ContentException;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 原型表：每一类东西的默认属性。
 * <p>
 * 两种用法：
 * <ul>
 *   <li>加载 {@code instance.yaml} 时，把默认值合并进实例；</li>
 *   <li>{@code ENT_CREATE} 创建时，先套默认值，规则只写差异。</li>
 * </ul>
 * <p>
 * 数值在这里就归一化成 Double。好处是合并进实例后不需要再转一次，
 * 也避免"模板里的 5 是 Integer、实例里的 5.0 是 Double"这种不一致。
 */
public final class PrototypeCatalog {

    private static final TypeReference<List<RawPrototype>> LIST = new TypeReference<>() {};

    private final Map<String, Map<String, Object>> byKey;

    private PrototypeCatalog(Map<String, Map<String, Object>> byKey) {
        this.byKey = byKey;
    }

    /** 空表：不合并、不校验。给只关心"能建实体"的单元测试用。 */
    public static PrototypeCatalog empty() {
        return new PrototypeCatalog(Map.of());
    }

    public static PrototypeCatalog load(String resource) {
        try (InputStream in = PrototypeCatalog.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new ContentException(resource, 0, "资源不存在（检查路径与 resources 目录）");
            }
            return fromRaws(resource, Yaml.MAPPER.readValue(in, LIST));
        } catch (JsonProcessingException ex) {
            JsonLocation loc = ex.getLocation();
            throw new ContentException(resource,
                    loc == null ? 0 : loc.getLineNr(),
                    ex.getOriginalMessage(), ex);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    private static PrototypeCatalog fromRaws(String resource, List<RawPrototype> raws) {
        Map<String, Map<String, Object>> map = new LinkedHashMap<>();

        for (int i = 0; i < raws.size(); i++) {
            RawPrototype raw = raws.get(i);
            if (raw == null || raw.key() == null || raw.key().isBlank()) {
                throw new ContentException(resource, 0, "第 " + (i + 1) + " 个原型缺少 key");
            }

            Map<String, Object> attrs = new LinkedHashMap<>();
            if (raw.attrs() != null) {
                for (Map.Entry<String, Object> entry : raw.attrs().entrySet()) {
                    Object value = entry.getValue();
                    if (value == null) {
                        throw new ContentException(resource, 0,
                                "原型 " + raw.key() + " 的属性 " + entry.getKey() + " 值为空");
                    }
                    // 数值归一化：YAML 的 6 是 Integer，这里统一成 Double
                    attrs.put(entry.getKey(), (value instanceof Number n) ? n.doubleValue() : value);
                }
            }

            if (map.putIfAbsent(raw.key(), Collections.unmodifiableMap(attrs)) != null) {
                throw new ContentException(resource, 0, "原型 key 重复: " + raw.key());
            }
        }
        return new PrototypeCatalog(Collections.unmodifiableMap(map));
    }

    /** 空表说明"没有原型信息"，此时加载器不合并也不校验。 */
    public boolean isEmpty() {
        return byKey.isEmpty();
    }

    public boolean has(String key) {
        return byKey.containsKey(key);
    }

    /** 默认属性；没有登记时返回空表。 */
    public Map<String, Object> defaults(String key) {
        return byKey.getOrDefault(key, Map.of());
    }

    /** 已登记的原型键，供报错信息与调试使用。 */
    public Set<String> keys() {
        return byKey.keySet();
    }

    /** YAML 里一条原型的原始形状。 */
    record RawPrototype(String key, Map<String, Object> attrs) {}
}
