package com.textrpg.core.content.catalog;

import com.fasterxml.jackson.core.JsonLocation;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.textrpg.core.content.base.ContentException;
import com.textrpg.core.content.base.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 战利品表：死亡时按条目逐个掷点，生成物品进尸体容器。
 * <p>
 * 第一版只支持"独立概率条目 + 数量区间"，不做权重池、条件掉落或嵌套表。
 * 所有骰点发生在死亡那一刻，结果立即成为尸体里的实体并随存档保存。
 */
public final class LootCatalog {

    private static final TypeReference<List<RawTable>> TABLES = new TypeReference<>() {};

    private final String resource;
    private final Map<String, Table> byId;

    private LootCatalog(String resource, Map<String, Table> byId) {
        this.resource = resource;
        this.byId = Collections.unmodifiableMap(byId);
    }

    public record Table(String id, List<Entry> entries) {
        public Table {
            entries = List.copyOf(entries);
        }
    }

    public record Entry(String item, String name, double chance, int min, int max,
                        Map<String, Object> attrs) {
        public Entry {
            attrs = Collections.unmodifiableMap(new LinkedHashMap<>(attrs));
        }
    }

    public static LootCatalog empty() {
        return new LootCatalog("", Map.of());
    }

    public static LootCatalog load(String resource) {
        try (InputStream in = LootCatalog.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new ContentException(resource, 0, "资源不存在（检查路径与 resources 目录）");
            }
            return fromRaws(resource, Yaml.MAPPER.readValue(in, TABLES));
        } catch (JsonProcessingException ex) {
            JsonLocation loc = ex.getLocation();
            throw new ContentException(resource,
                    loc == null ? 0 : loc.getLineNr(),
                    ex.getOriginalMessage(), ex);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    private static LootCatalog fromRaws(String resource, List<RawTable> raws) {
        if (raws == null) return new LootCatalog(resource, Map.of());
        Map<String, Table> map = new LinkedHashMap<>();
        Set<String> seen = new LinkedHashSet<>();

        for (int i = 0; i < raws.size(); i++) {
            RawTable raw = raws.get(i);
            if (raw == null || raw.id() == null || raw.id().isBlank()) {
                throw new ContentException(resource, 0, "第 " + (i + 1) + " 个掉落表缺少 id");
            }
            if (!seen.add(raw.id())) {
                throw new ContentException(resource, 0, "掉落表 id 重复: " + raw.id());
            }
            if (raw.entries() == null) {
                throw new ContentException(resource, 0, "掉落表 " + raw.id() + " 缺少 entries");
            }

            List<Entry> entries = new ArrayList<>();
            for (int j = 0; j < raw.entries().size(); j++) {
                entries.add(toEntry(resource, raw.id(), j, raw.entries().get(j)));
            }
            map.put(raw.id(), new Table(raw.id(), entries));
        }
        return new LootCatalog(resource, map);
    }

    private static Entry toEntry(String resource, String tableId, int index, RawEntry raw) {
        String where = "掉落表 " + tableId + " 第 " + (index + 1) + " 条";
        if (raw == null) {
            throw new ContentException(resource, 0, where + " 是空条目");
        }
        if (raw.item() == null || raw.item().isBlank()) {
            throw new ContentException(resource, 0, where + " 缺少 item");
        }
        if (raw.name() == null || raw.name().isBlank()) {
            throw new ContentException(resource, 0, where + " 缺少 name");
        }

        double chance = raw.chance() == null ? 1.0 : raw.chance();
        if (Double.isNaN(chance) || chance < 0.0 || chance > 1.0) {
            throw new ContentException(resource, 0,
                    where + " 的 chance 必须在 0 到 1 之间: " + chance);
        }

        int min = raw.min() == null ? 1 : raw.min();
        int max = raw.max() == null ? Math.max(min, 1) : raw.max();
        if (min < 1 || max < min) {
            throw new ContentException(resource, 0,
                    where + " 的数量区间非法: min=" + min + ", max=" + max);
        }

        Map<String, Object> attrs = new LinkedHashMap<>();
        if (raw.attrs() != null) {
            for (Map.Entry<String, Object> entry : raw.attrs().entrySet()) {
                Object value = entry.getValue();
                if (value == null) {
                    throw new ContentException(resource, 0,
                            where + " 的属性 " + entry.getKey() + " 值为空");
                }
                attrs.put(entry.getKey(), (value instanceof Number n) ? n.doubleValue() : value);
            }
        }
        return new Entry(raw.item(), raw.name(), chance, min, max, attrs);
    }

    public boolean has(String id) {
        return byId.containsKey(id);
    }

    public Table table(String id) {
        return byId.get(id);
    }

    public Set<String> ids() {
        return byId.keySet();
    }

    public boolean isEmpty() {
        return byId.isEmpty();
    }

    /**
     * 启动时校验：掉落条目引用的物品原型、以及生物原型引用的掉落表都必须存在。
     * 掉落的错误不应该等到玩家杀死第一只动物才暴露。
     */
    public void validate(PrototypeCatalog prototypes) {
        for (Table table : byId.values()) {
            for (Entry entry : table.entries()) {
                if (!prototypes.has(entry.item())) {
                    throw new ContentException(resource, 0,
                            "掉落表 " + table.id() + " 引用了未登记的原型: " + entry.item());
                }
            }
        }
        for (String key : prototypes.keys()) {
            Object raw = prototypes.defaults(key).get("loot_table");
            if (!(raw instanceof String id) || id.isBlank()) continue;
            if (!byId.containsKey(id)) {
                throw new ContentException(resource, 0,
                        "原型 " + key + " 引用了不存在的掉落表: " + id);
            }
        }
    }

    record RawTable(String id, List<RawEntry> entries) {}

    record RawEntry(String item, String name, Double chance, Integer min, Integer max,
                    Map<String, Object> attrs) {}
}
